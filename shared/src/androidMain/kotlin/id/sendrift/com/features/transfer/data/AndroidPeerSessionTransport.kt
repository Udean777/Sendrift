package id.sendrift.com.features.transfer.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import id.sendrift.com.features.transfer.domain.ChunkProgress
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.MAX_TEXT_PREVIEW_BYTES
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.PeerOfferOutcome
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.isTextLikeFile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds

class AndroidPeerSessionTransport(
    private val context: Context,
    private val identity: LocalDeviceIdentity,
    private val activePort: AtomicInteger,
) : PeerSessionTransport {
    private val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val incomingEvents = MutableSharedFlow<IncomingServerEvent>(extraBufferCapacity = 64)

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    private data class IncomingDecision(
        val accept: Boolean,
        val busy: Boolean = false,
        val reason: String? = null,
    )

    private data class ActiveConnectionHandle(
        val socket: Socket,
        val decisionDeferred: CompletableDeferred<IncomingDecision>? = null,
    )

    private val activeConnections = ConcurrentHashMap<String, ActiveConnectionHandle>()

    override fun observeIncomingEvents(): Flow<IncomingServerEvent> = incomingEvents.asSharedFlow()

    override suspend fun startServer(preferredPort: Int): Int =
        withContext(Dispatchers.IO) {
            val existing = serverSocket
            if (existing != null && !existing.isClosed && acceptJob?.isActive == true) {
                return@withContext existing.localPort
            }

            val bound =
                runCatching {
                    ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(preferredPort))
                    }
                }.getOrElse {
                    ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(0))
                    }
                }

            serverSocket = bound
            activePort.set(bound.localPort)

            acceptJob =
                serverScope.launch {
                    while (isActive && !bound.isClosed) {
                        val client =
                            runCatching { bound.accept() }.getOrNull() ?: break
                        launch {
                            handleIncomingClient(client)
                        }
                    }
                }

            bound.localPort
        }

    override suspend fun stopServer() {
        withContext(Dispatchers.IO) {
            acceptJob?.cancel()
            acceptJob = null
            runCatching { serverSocket?.close() }
            serverSocket = null
            activeConnections.values.forEach { handle ->
                runCatching { handle.socket.close() }
            }
            activeConnections.clear()
        }
    }

    override fun sendOfferAndStream(
        session: TransferSession,
        verificationCode: String,
        approvalTimeoutMs: Long,
        chunkSizeBytes: Int,
    ): Flow<OutgoingTransferEvent> =
        flow {
            val socket = Socket()
            val sessionId = session.sessionId
            activeConnections[sessionId] = ActiveConnectionHandle(socket = socket)

            try {
                socket.soTimeout = 0
                socket.connect(InetSocketAddress(session.peer.host, session.peer.port), CONNECT_TIMEOUT_MS)
                val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
                val output = BufferedOutputStream(socket.getOutputStream())

                val offer =
                    session.toWireOffer(
                        senderId = identity.id,
                        senderName = identity.name,
                        senderOs = identity.os,
                        senderPort = activePort.get(),
                        verificationCode = verificationCode,
                    )
                output.write(
                    PeerWireProtocol.encodeControlFrame(
                        PeerWireProtocol.TYPE_OFFER,
                        PeerWireProtocol.encodeJson(offer),
                    ),
                )
                output.flush()
                emit(OutgoingTransferEvent.WaitingForApproval)

                val responseFrame =
                    withTimeoutOrNull(approvalTimeoutMs.milliseconds) {
                        readNextFrame(input)
                    }

                if (responseFrame == null) {
                    runCatching {
                        output.write(
                            PeerWireProtocol.encodeControlFrame(
                                PeerWireProtocol.TYPE_CANCEL,
                                PeerWireProtocol.encodeJson(
                                    WireSessionCancel(sessionId, "Request timed out"),
                                ),
                            ),
                        )
                        output.flush()
                    }
                    emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.TimedOut))
                    return@flow
                }

                val (frameType, payload) = responseFrame
                if (frameType == PeerWireProtocol.TYPE_CANCEL) {
                    emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Cancelled))
                    return@flow
                }
                if (frameType != PeerWireProtocol.TYPE_RESPONSE) {
                    emit(
                        OutgoingTransferEvent.Terminated(
                            PeerOfferOutcome.Failed("Unexpected handshake response ($frameType)"),
                        ),
                    )
                    return@flow
                }

                val response = PeerWireProtocol.decodeJson<WireOfferResponse>(payload)
                when (response.decision) {
                    PeerWireProtocol.DECISION_ACCEPTED -> emit(OutgoingTransferEvent.PeerAccepted)
                    PeerWireProtocol.DECISION_BUSY -> {
                        emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Busy(response.reason)))
                        return@flow
                    }

                    PeerWireProtocol.DECISION_DECLINED -> {
                        emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Declined(response.reason)))
                        return@flow
                    }

                    else -> {
                        emit(
                            OutgoingTransferEvent.Terminated(
                                PeerOfferOutcome.Failed("Unknown decision: ${response.decision}"),
                            ),
                        )
                        return@flow
                    }
                }

                val buffer = ByteArray(chunkSizeBytes.coerceAtLeast(4096))
                val samplePattern =
                    ByteArray(buffer.size) { index -> ((index * 31) and 0xFF).toByte() }
                val completedItems = mutableListOf<TransferItem>()
                val transferStartNs = System.nanoTime()
                var totalSentBytes = 0L

                for (item in session.items) {
                    output.write(
                        PeerWireProtocol.encodeControlFrame(
                            PeerWireProtocol.TYPE_FILE_START,
                            PeerWireProtocol.encodeJson(
                                WireFileStart(
                                    sessionId = sessionId,
                                    itemId = item.id,
                                    fileName = item.fileName,
                                    mimeType = item.mimeType,
                                    sizeBytes = item.sizeBytes,
                                    kind = item.kind,
                                ),
                            ),
                        ),
                    )

                    var sentForItem = 0L
                    var chunksSinceEmit = 0

                    val inlineText = item.textContent
                    val uri = item.localUri?.takeIf { it.isNotBlank() }?.let(Uri::parse)
                    val capturePreview =
                        inlineText == null &&
                            uri != null &&
                            isTextLikeFile(item.fileName, item.mimeType) &&
                            item.sizeBytes <= MAX_TEXT_PREVIEW_BYTES
                    val previewBuffer = if (capturePreview) ByteArrayOutputStream() else null

                    if (inlineText != null) {
                        val textBytes = inlineText.encodeToByteArray()
                        var offset = 0
                        while (offset < textBytes.size) {
                            val chunkLen = min(buffer.size, textBytes.size - offset)
                            output.write(
                                PeerWireProtocol.encodeChunkFrame(
                                    itemId = item.id,
                                    chunkBytes = textBytes,
                                    length = chunkLen,
                                    startIndex = offset,
                                ),
                            )
                            offset += chunkLen
                            sentForItem += chunkLen
                            totalSentBytes += chunkLen
                            chunksSinceEmit++
                            if (chunksSinceEmit >= PROGRESS_EMIT_CHUNK_INTERVAL || offset >= textBytes.size) {
                                output.flush()
                                emit(
                                    OutgoingTransferEvent.Progress(
                                        ChunkProgress(
                                            itemId = item.id,
                                            bytesTransferred = sentForItem,
                                            throughputMbps = computeThroughputMbps(totalSentBytes, transferStartNs),
                                        ),
                                    ),
                                )
                                chunksSinceEmit = 0
                            }
                        }
                    } else if (uri != null) {
                        val stream =
                            context.contentResolver.openInputStream(uri)
                                ?: throw IllegalStateException("Cannot read file ${item.fileName}")
                        stream.use { fileIn ->
                            while (true) {
                                val read = fileIn.read(buffer)
                                if (read <= 0) break
                                output.write(PeerWireProtocol.encodeChunkFrame(item.id, buffer, read))
                                if (previewBuffer != null && previewBuffer.size() + read <= MAX_TEXT_PREVIEW_BYTES) {
                                    previewBuffer.write(buffer, 0, read)
                                }
                                sentForItem += read
                                totalSentBytes += read
                                chunksSinceEmit++
                                if (chunksSinceEmit >= PROGRESS_EMIT_CHUNK_INTERVAL) {
                                    output.flush()
                                    emit(
                                        OutgoingTransferEvent.Progress(
                                            ChunkProgress(
                                                itemId = item.id,
                                                bytesTransferred = sentForItem.coerceAtMost(item.sizeBytes),
                                                throughputMbps = computeThroughputMbps(totalSentBytes, transferStartNs),
                                            ),
                                        ),
                                    )
                                    chunksSinceEmit = 0
                                }
                            }
                        }
                    } else {
                        while (sentForItem < item.sizeBytes) {
                            val remaining = item.sizeBytes - sentForItem
                            val chunkLen = min(buffer.size.toLong(), remaining).toInt()
                            output.write(PeerWireProtocol.encodeChunkFrame(item.id, samplePattern, chunkLen))
                            sentForItem += chunkLen
                            totalSentBytes += chunkLen
                            chunksSinceEmit++
                            if (chunksSinceEmit >= PROGRESS_EMIT_CHUNK_INTERVAL || sentForItem >= item.sizeBytes) {
                                output.flush()
                                emit(
                                    OutgoingTransferEvent.Progress(
                                        ChunkProgress(
                                            itemId = item.id,
                                            bytesTransferred = sentForItem,
                                            throughputMbps = computeThroughputMbps(totalSentBytes, transferStartNs),
                                        ),
                                    ),
                                )
                                chunksSinceEmit = 0
                            }
                        }
                    }

                    output.write(
                        PeerWireProtocol.encodeControlFrame(
                            PeerWireProtocol.TYPE_FILE_END,
                            PeerWireProtocol.encodeJson(WireFileEnd(sessionId = sessionId, itemId = item.id)),
                        ),
                    )
                    output.flush()

                    val ackFrame = readNextFrame(input)
                    if (ackFrame == null || ackFrame.first != PeerWireProtocol.TYPE_SESSION_ACK) {
                        throw IllegalStateException("Recipient disconnected before acknowledging ${item.fileName}")
                    }

                    emit(
                        OutgoingTransferEvent.Progress(
                            ChunkProgress(
                                itemId = item.id,
                                bytesTransferred = item.sizeBytes.coerceAtLeast(sentForItem),
                                throughputMbps = computeThroughputMbps(totalSentBytes, transferStartNs),
                            ),
                        ),
                    )
                    val capturedPreviewText =
                        previewBuffer
                            ?.takeIf { it.size() > 0 }
                            ?.toByteArray()
                            ?.decodeToString()
                            ?.takeIf { it.isNotBlank() }
                    completedItems.add(
                        item.copy(
                            bytesTransferred = item.sizeBytes.coerceAtLeast(sentForItem),
                            textContent = item.textContent ?: capturedPreviewText,
                        ),
                    )
                }

                emit(OutgoingTransferEvent.Completed(completedItems))
            } catch (_: EOFException) {
                emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Cancelled))
            } catch (t: Throwable) {
                if (socket.isClosed) {
                    emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Cancelled))
                } else {
                    emit(
                        OutgoingTransferEvent.Terminated(
                            PeerOfferOutcome.Failed(t.message ?: "Connection failed"),
                        ),
                    )
                }
            } finally {
                activeConnections.remove(sessionId)
                runCatching { socket.close() }
            }
        }.flowOn(Dispatchers.IO)

    override suspend fun respondToOffer(
        sessionId: String,
        accept: Boolean,
        busy: Boolean,
        reason: String?,
    ) {
        activeConnections[sessionId]?.decisionDeferred?.complete(
            IncomingDecision(accept = accept, busy = busy, reason = reason),
        )
    }

    override suspend fun cancelSession(
        sessionId: String,
        reason: String?,
    ) {
        withContext(Dispatchers.IO) {
            val handle = activeConnections.remove(sessionId) ?: return@withContext
            handle.decisionDeferred?.complete(IncomingDecision(accept = false, reason = reason))
            runCatching {
                val out = handle.socket.getOutputStream()
                out.write(
                    PeerWireProtocol.encodeControlFrame(
                        PeerWireProtocol.TYPE_CANCEL,
                        PeerWireProtocol.encodeJson(WireSessionCancel(sessionId, reason)),
                    ),
                )
                out.flush()
            }
            runCatching { handle.socket.close() }
        }
    }

    private suspend fun handleIncomingClient(socket: Socket) {
        var sessionId: String? = null
        val frames = Channel<Pair<Byte, ByteArray>>(capacity = 16)
        val readerJob =
            serverScope.launch {
                val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
                try {
                    while (isActive) {
                        val frame = readNextFrame(input) ?: break
                        frames.send(frame)
                    }
                } catch (_: Throwable) {
                    // Socket closed or EOF
                } finally {
                    frames.close()
                }
            }

        try {
            val firstFrame = frames.receiveCatching().getOrNull() ?: return
            if (firstFrame.first != PeerWireProtocol.TYPE_OFFER) return

            val offer = PeerWireProtocol.decodeJson<WireTransferOffer>(firstFrame.second)
            val remoteHost = socket.inetAddress?.hostAddress ?: "127.0.0.1"
            val session = offer.toIncomingSession(remoteHost)
            sessionId = session.sessionId

            val decisionDeferred = CompletableDeferred<IncomingDecision>()
            activeConnections[session.sessionId] =
                ActiveConnectionHandle(socket = socket, decisionDeferred = decisionDeferred)

            val expiresAtMs = System.currentTimeMillis() + APPROVAL_TIMEOUT_MS
            incomingEvents.emit(
                IncomingServerEvent.OfferReceived(
                    session = session,
                    verificationCode = offer.verificationCode,
                    expiresAtMs = expiresAtMs,
                ),
            )

            val output = withContext(Dispatchers.IO) { BufferedOutputStream(socket.getOutputStream()) }
            val decision =
                select<IncomingDecision?> {
                    decisionDeferred.onAwait { it }
                    frames.onReceiveCatching { result ->
                        val frame = result.getOrNull()
                        val reason =
                            if (frame?.first == PeerWireProtocol.TYPE_CANCEL) {
                                runCatching {
                                    PeerWireProtocol.decodeJson<WireSessionCancel>(frame.second).reason
                                }.getOrNull()
                            } else {
                                null
                            }
                        incomingEvents.emit(
                            IncomingServerEvent.RemoteCancelled(
                                sessionId = session.sessionId,
                                reason = reason ?: "${session.peer.name} cancelled the request",
                            ),
                        )
                        null
                    }
                } ?: return

            val responseDecision =
                when {
                    decision.busy -> PeerWireProtocol.DECISION_BUSY
                    decision.accept -> PeerWireProtocol.DECISION_ACCEPTED
                    else -> PeerWireProtocol.DECISION_DECLINED
                }
            output.write(
                PeerWireProtocol.encodeControlFrame(
                    PeerWireProtocol.TYPE_RESPONSE,
                    PeerWireProtocol.encodeJson(
                        WireOfferResponse(
                            sessionId = session.sessionId,
                            decision = responseDecision,
                            reason = decision.reason,
                        ),
                    ),
                ),
            )
            output.flush()

            if (!decision.accept || decision.busy) {
                return
            }

            incomingEvents.emit(IncomingServerEvent.ReceiveStarted(session.sessionId))
            receiveSessionFiles(session, frames, output)
        } catch (t: Throwable) {
            val activeId = sessionId
            if (activeId != null) {
                incomingEvents.emit(
                    IncomingServerEvent.ReceiveFailed(
                        sessionId = activeId,
                        message = t.message ?: "Failed receiving file",
                    ),
                )
            }
        } finally {
            readerJob.cancel()
            frames.close()
            sessionId?.let { activeConnections.remove(it) }
            runCatching { socket.close() }
        }
    }

    private suspend fun receiveSessionFiles(
        session: TransferSession,
        frames: Channel<Pair<Byte, ByteArray>>,
        output: BufferedOutputStream,
    ) {
        val savedItems = mutableListOf<TransferItem>()
        val itemsById = session.items.associateBy { it.id }
        val startNs = System.nanoTime()
        var totalReceived = 0L

        var currentTarget: IncomingWriteTarget? = null
        var currentPreviewBuffer: ByteArrayOutputStream? = null
        var currentItem: TransferItem? = null
        var currentBytes = 0L
        var chunksSinceEmit = 0

        try {
            for ((type, payload) in frames) {
                when (type) {
                    PeerWireProtocol.TYPE_CANCEL -> {
                        val reason =
                            runCatching {
                                PeerWireProtocol.decodeJson<WireSessionCancel>(payload).reason
                            }.getOrNull()
                        currentTarget?.abort()
                        incomingEvents.emit(
                            IncomingServerEvent.RemoteCancelled(
                                sessionId = session.sessionId,
                                reason = reason ?: "${session.peer.name} cancelled the transfer",
                            ),
                        )
                        return
                    }

                    PeerWireProtocol.TYPE_FILE_START -> {
                        val start = PeerWireProtocol.decodeJson<WireFileStart>(payload)
                        val baseItem =
                            itemsById[start.itemId]?.copy(kind = start.kind)
                                ?: TransferItem(
                                    id = start.itemId,
                                    fileName = sanitizeReceivedFileName(start.fileName),
                                    mimeType = start.mimeType,
                                    sizeBytes = start.sizeBytes,
                                    kind = start.kind,
                                )
                        currentItem = baseItem
                        currentBytes = 0L
                        chunksSinceEmit = 0
                        val isInlineText =
                            (baseItem.kind == TransferItemKind.TEXT || baseItem.kind == TransferItemKind.LINK) &&
                                baseItem.sizeBytes <= PeerWireProtocol.MAX_INLINE_TEXT_BYTES
                        currentTarget =
                            if (isInlineText) {
                                openInlineTextTarget()
                            } else {
                                openIncomingTarget(baseItem.fileName, baseItem.mimeType)
                            }
                        currentPreviewBuffer =
                            if (
                                !isInlineText &&
                                isTextLikeFile(baseItem.fileName, baseItem.mimeType) &&
                                baseItem.sizeBytes <= MAX_TEXT_PREVIEW_BYTES
                            ) {
                                ByteArrayOutputStream()
                            } else {
                                null
                            }
                    }

                    PeerWireProtocol.TYPE_FILE_CHUNK -> {
                        val (itemId, bytes) = PeerWireProtocol.decodeChunkPayload(payload)
                        val target = currentTarget ?: continue
                        target.stream.write(bytes)
                        currentPreviewBuffer?.let { preview ->
                            if (preview.size() + bytes.size <= MAX_TEXT_PREVIEW_BYTES) {
                                preview.write(bytes)
                            }
                        }
                        currentBytes += bytes.size
                        totalReceived += bytes.size
                        chunksSinceEmit++
                        if (chunksSinceEmit >= PROGRESS_EMIT_CHUNK_INTERVAL) {
                            incomingEvents.emit(
                                IncomingServerEvent.ReceiveProgress(
                                    sessionId = session.sessionId,
                                    update =
                                        ChunkProgress(
                                            itemId = itemId,
                                            bytesTransferred = currentBytes,
                                            throughputMbps = computeThroughputMbps(totalReceived, startNs),
                                        ),
                                ),
                            )
                            chunksSinceEmit = 0
                        }
                    }

                    PeerWireProtocol.TYPE_FILE_END -> {
                        val end = PeerWireProtocol.decodeJson<WireFileEnd>(payload)
                        val commitResult = currentTarget?.commit()
                        currentTarget = null
                        val previewText =
                            currentPreviewBuffer
                                ?.takeIf { it.size() > 0 }
                                ?.toByteArray()
                                ?.decodeToString()
                                ?.takeIf { it.isNotBlank() }
                        currentPreviewBuffer = null
                        val item = currentItem
                        if (item != null) {
                            val finalBytes = currentBytes.coerceAtLeast(item.sizeBytes)
                            incomingEvents.emit(
                                IncomingServerEvent.ReceiveProgress(
                                    sessionId = session.sessionId,
                                    update =
                                        ChunkProgress(
                                            itemId = end.itemId,
                                            bytesTransferred = finalBytes,
                                            throughputMbps = computeThroughputMbps(totalReceived, startNs),
                                        ),
                                ),
                            )
                            savedItems.add(
                                item.copy(
                                    bytesTransferred = finalBytes,
                                    localUri = commitResult?.savedUri,
                                    textContent = commitResult?.textContent ?: previewText ?: item.textContent,
                                ),
                            )
                        }
                        output.write(
                            PeerWireProtocol.encodeControlFrame(
                                PeerWireProtocol.TYPE_SESSION_ACK,
                                PeerWireProtocol.encodeJson(
                                    WireSessionAck(
                                        sessionId = session.sessionId,
                                        bytesReceived = currentBytes,
                                    ),
                                ),
                            ),
                        )
                        output.flush()
                        currentItem = null

                        if (savedItems.size >= session.items.size) {
                            incomingEvents.emit(
                                IncomingServerEvent.ReceiveCompleted(
                                    sessionId = session.sessionId,
                                    savedItems = savedItems,
                                ),
                            )
                            return
                        }
                    }
                }
            }

            if (savedItems.size >= session.items.size) {
                incomingEvents.emit(
                    IncomingServerEvent.ReceiveCompleted(
                        sessionId = session.sessionId,
                        savedItems = savedItems,
                    ),
                )
            } else {
                currentTarget?.abort()
                incomingEvents.emit(
                    IncomingServerEvent.ReceiveFailed(
                        sessionId = session.sessionId,
                        message = "Connection closed before all files were received",
                    ),
                )
            }
        } catch (t: Throwable) {
            currentTarget?.abort()
            throw t
        }
    }

    private fun readNextFrame(input: DataInputStream): Pair<Byte, ByteArray>? =
        try {
            val length = input.readInt()
            if (length <= 0 || length > PeerWireProtocol.MAX_FRAME_BYTES) {
                throw IllegalStateException("Invalid frame length: $length")
            }
            val type = input.readByte()
            val payload = ByteArray(length - 1)
            input.readFully(payload)
            type to payload
        } catch (_: EOFException) {
            null
        }

    private fun computeThroughputMbps(
        bytes: Long,
        startNs: Long,
    ): Double {
        val elapsedSec = ((System.nanoTime() - startNs).coerceAtLeast(1_000_000L)) / 1_000_000_000.0
        return (bytes / (1024.0 * 1024.0)) / elapsedSec
    }

    private data class IncomingCommitResult(
        val savedUri: String? = null,
        val textContent: String? = null,
    )

    private interface IncomingWriteTarget {
        val stream: OutputStream

        fun commit(): IncomingCommitResult

        fun abort()
    }

    private fun openInlineTextTarget(): IncomingWriteTarget {
        val buffer = ByteArrayOutputStream()
        return object : IncomingWriteTarget {
            override val stream: OutputStream = buffer

            override fun commit(): IncomingCommitResult {
                val text = buffer.toByteArray().decodeToString()
                return IncomingCommitResult(savedUri = null, textContent = text)
            }

            override fun abort() {
                buffer.reset()
            }
        }
    }

    private fun openIncomingTarget(
        fileName: String,
        mimeType: String,
    ): IncomingWriteTarget {
        val safeName = sanitizeReceivedFileName(fileName)
        val normalizedMime = mimeType.ifBlank { "application/octet-stream" }.lowercase()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val (collectionUri, relativeDir) =
                when {
                    normalizedMime in GALLERY_IMAGE_MIMES ->
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_PICTURES}/Sendrift"
                    normalizedMime in GALLERY_VIDEO_MIMES ->
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_MOVIES}/Sendrift"
                    else ->
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_DOWNLOADS}/Sendrift"
                }

            val insertedUri =
                runCatching {
                    val values =
                        ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                            put(MediaStore.MediaColumns.MIME_TYPE, normalizedMime)
                            put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
                            put(MediaStore.MediaColumns.IS_PENDING, 1)
                        }
                    resolver.insert(collectionUri, values)
                }.getOrNull()
                    ?: run {
                        val fallbackValues =
                            ContentValues().apply {
                                put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                                put(MediaStore.MediaColumns.MIME_TYPE, normalizedMime)
                                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Sendrift")
                                put(MediaStore.MediaColumns.IS_PENDING, 1)
                            }
                        resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, fallbackValues)
                    }
                    ?: throw IllegalStateException("Unable to create MediaStore download for $safeName")

            val out =
                resolver.openOutputStream(insertedUri)
                    ?: throw IllegalStateException("Unable to open output stream for $safeName")
            return object : IncomingWriteTarget {
                override val stream: OutputStream = BufferedOutputStream(out)

                override fun commit(): IncomingCommitResult {
                    stream.flush()
                    stream.close()
                    val doneValues =
                        ContentValues().apply {
                            put(MediaStore.MediaColumns.IS_PENDING, 0)
                        }
                    resolver.update(insertedUri, doneValues, null, null)
                    return IncomingCommitResult(savedUri = insertedUri.toString())
                }

                override fun abort() {
                    runCatching { stream.close() }
                    runCatching { resolver.delete(insertedUri, null, null) }
                }
            }
        }

        val dir =
            File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
                "Sendrift",
            )
        dir.mkdirs()
        val destFile = resolveUniqueFile(dir, safeName)
        val out = BufferedOutputStream(FileOutputStream(destFile))
        return object : IncomingWriteTarget {
            override val stream: OutputStream = out

            override fun commit(): IncomingCommitResult {
                stream.flush()
                stream.close()
                return IncomingCommitResult(savedUri = Uri.fromFile(destFile).toString())
            }

            override fun abort() {
                runCatching { stream.close() }
                runCatching { destFile.delete() }
            }
        }
    }

    private fun resolveUniqueFile(
        dir: File,
        fileName: String,
    ): File {
        val candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val base = fileName.substringBeforeLast('.', fileName)
        val ext = fileName.substringAfterLast('.', "")
        var index = 1
        while (true) {
            val nextName = if (ext.isNotEmpty()) "$base ($index).$ext" else "$base ($index)"
            val file = File(dir, nextName)
            if (!file.exists()) return file
            index++
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 5_000
        const val PROGRESS_EMIT_CHUNK_INTERVAL = 4
        const val APPROVAL_TIMEOUT_MS = 45_000L

        val GALLERY_IMAGE_MIMES =
            setOf(
                "image/jpeg",
                "image/jpg",
                "image/png",
                "image/webp",
                "image/gif",
                "image/heic",
                "image/heif",
            )

        val GALLERY_VIDEO_MIMES =
            setOf(
                "video/mp4",
                "video/quicktime",
                "video/webm",
                "video/x-matroska",
                "video/3gpp",
            )
    }
}
