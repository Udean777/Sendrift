package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.ChunkProgress
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.MAX_TEXT_PREVIEW_BYTES
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.PeerOfferOutcome
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.isTextLikeFile
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSLock
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.closeFile
import platform.Foundation.create
import platform.Foundation.fileHandleForReadingFromURL
import platform.Foundation.fileHandleForWritingToURL
import platform.Foundation.readDataOfLength
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeData
import platform.Network.nw_connection_cancel
import platform.Network.nw_connection_copy_endpoint
import platform.Network.nw_connection_create
import platform.Network.nw_connection_receive
import platform.Network.nw_connection_send
import platform.Network.nw_connection_set_queue
import platform.Network.nw_connection_set_state_changed_handler
import platform.Network.nw_connection_start
import platform.Network.nw_connection_state_cancelled
import platform.Network.nw_connection_state_failed
import platform.Network.nw_connection_state_ready
import platform.Network.nw_connection_t
import platform.Network.nw_content_context_create
import platform.Network.nw_endpoint_copy_address_string
import platform.Network.nw_endpoint_create_host
import platform.Network.nw_listener_cancel
import platform.Network.nw_listener_create_with_port
import platform.Network.nw_listener_get_port
import platform.Network.nw_listener_set_advertise_descriptor
import platform.Network.nw_listener_set_new_connection_handler
import platform.Network.nw_listener_set_queue
import platform.Network.nw_listener_set_state_changed_handler
import platform.Network.nw_listener_start
import platform.Network.nw_listener_state_failed
import platform.Network.nw_listener_state_ready
import platform.Network.nw_listener_t
import platform.Network.nw_parameters_copy_default_protocol_stack
import platform.Network.nw_parameters_create
import platform.Network.nw_parameters_set_include_peer_to_peer
import platform.Network.nw_protocol_stack_set_transport_protocol
import platform.Network.nw_tcp_create_options
import platform.darwin.dispatch_data_apply
import platform.darwin.dispatch_data_create
import platform.darwin.dispatch_data_get_size
import platform.darwin.dispatch_queue_create
import platform.posix.memcpy
import kotlin.coroutines.resume
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class IosNwPeerSessionTransport(
    private val node: IosLocalNetworkNode,
) : PeerSessionTransport {
    private val transportScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val incomingEvents = MutableSharedFlow<IncomingServerEvent>(extraBufferCapacity = 64)
    private val queue = dispatch_queue_create("id.sendrift.com.p2p", null)
    private val frameMessageContext = nw_content_context_create("sendrift-frame")

    private data class IncomingDecision(
        val accept: Boolean,
        val busy: Boolean = false,
        val reason: String? = null,
    )

    private data class ConnectionHandle(
        val connection: nw_connection_t,
        val decisionDeferred: CompletableDeferred<IncomingDecision>? = null,
    )

    private val connectionsLock = NSLock()
    private val activeConnections = mutableMapOf<String, ConnectionHandle>()
    private var activeListener: nw_listener_t = null

    private fun putConnection(
        sessionId: String,
        handle: ConnectionHandle,
    ) {
        connectionsLock.lock()
        try {
            activeConnections[sessionId] = handle
        } finally {
            connectionsLock.unlock()
        }
    }

    private fun getConnection(sessionId: String): ConnectionHandle? {
        connectionsLock.lock()
        return try {
            activeConnections[sessionId]
        } finally {
            connectionsLock.unlock()
        }
    }

    private fun removeConnection(sessionId: String): ConnectionHandle? {
        connectionsLock.lock()
        return try {
            activeConnections.remove(sessionId)
        } finally {
            connectionsLock.unlock()
        }
    }

    private fun clearConnections(): List<ConnectionHandle> {
        connectionsLock.lock()
        return try {
            val copy = activeConnections.values.toList()
            activeConnections.clear()
            copy
        } finally {
            connectionsLock.unlock()
        }
    }

    override fun observeIncomingEvents(): Flow<IncomingServerEvent> = incomingEvents.asSharedFlow()

    override suspend fun startServer(preferredPort: Int): Int {
        activeListener?.let { existing ->
            val port = nw_listener_get_port(existing).toInt()
            if (port > 0) return port
        }

        val params = createTcpParameters()
        val listener =
            nw_listener_create_with_port(preferredPort.toString(), params)
                ?: nw_listener_create_with_port("0", params)
                ?: throw IllegalStateException("Unable to create NWListener")

        activeListener = listener
        node.activeListener = listener
        nw_listener_set_queue(listener, queue)
        nw_listener_set_advertise_descriptor(listener, node.createAdvertiseDescriptor())

        val readyDeferred = CompletableDeferred<Int>()
        nw_listener_set_state_changed_handler(listener) { state, _ ->
            when (state) {
                nw_listener_state_ready -> {
                    val actualPort = nw_listener_get_port(listener).toInt()
                    node.activeListenerPort = if (actualPort > 0) actualPort else preferredPort
                    if (!readyDeferred.isCompleted) {
                        readyDeferred.complete(node.activeListenerPort)
                    }
                }

                nw_listener_state_failed -> {
                    if (!readyDeferred.isCompleted) {
                        readyDeferred.complete(preferredPort)
                    }
                }

                else -> Unit
            }
        }

        nw_listener_set_new_connection_handler(listener) { incomingConnection ->
            if (incomingConnection != null) {
                transportScope.launch {
                    handleIncomingConnection(incomingConnection)
                }
            }
        }

        nw_listener_start(listener)
        return withTimeoutOrNull(3_000.milliseconds) { readyDeferred.await() } ?: preferredPort
    }

    override suspend fun stopServer() {
        activeListener?.let { nw_listener_cancel(it) }
        activeListener = null
        node.activeListener = null
        clearConnections().forEach { handle ->
            handle.connection?.let { nw_connection_cancel(it) }
        }
    }

    override fun sendOfferAndStream(
        session: TransferSession,
        verificationCode: String,
        approvalTimeoutMs: Long,
        chunkSizeBytes: Int,
    ): Flow<OutgoingTransferEvent> =
        flow {
            val params = createTcpParameters()
            val endpoint =
                node.endpointForPeer(session.peer.id)
                    ?: nw_endpoint_create_host(session.peer.host, session.peer.port.toString())
            val connection = nw_connection_create(endpoint, params)
            val sessionId = session.sessionId
            putConnection(sessionId, ConnectionHandle(connection = connection))

            try {
                val connected = connectAndAwaitReady(connection)
                if (!connected) {
                    emit(
                        OutgoingTransferEvent.Terminated(
                            PeerOfferOutcome.Failed("Could not connect to ${session.peer.name}"),
                        ),
                    )
                    return@flow
                }

                val reader = NwFrameReader(connection)
                val offer =
                    session.toWireOffer(
                        senderId = node.identity.id,
                        senderName = node.identity.name,
                        senderOs = node.identity.os,
                        senderPort = node.activeListenerPort,
                        verificationCode = verificationCode,
                    )
                val sentOffer =
                    sendBytes(
                        connection,
                        PeerWireProtocol.encodeControlFrame(
                            PeerWireProtocol.TYPE_OFFER,
                            PeerWireProtocol.encodeJson(offer),
                        ),
                    )
                if (!sentOffer) {
                    emit(
                        OutgoingTransferEvent.Terminated(
                            PeerOfferOutcome.Failed("Failed sending transfer request"),
                        ),
                    )
                    return@flow
                }
                emit(OutgoingTransferEvent.WaitingForApproval)

                val responseFrame =
                    withTimeoutOrNull(approvalTimeoutMs.milliseconds) {
                        reader.readNextFrame()
                    }
                if (responseFrame == null) {
                    sendBytes(
                        connection,
                        PeerWireProtocol.encodeControlFrame(
                            PeerWireProtocol.TYPE_CANCEL,
                            PeerWireProtocol.encodeJson(WireSessionCancel(sessionId, "Request timed out")),
                        ),
                    )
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

                val safeChunk = chunkSizeBytes.coerceAtLeast(4096)
                val samplePattern = ByteArray(safeChunk) { index -> ((index * 31) and 0xFF).toByte() }
                val startSec = NSDate().timeIntervalSince1970
                var totalSent = 0L
                val completedItems = mutableListOf<TransferItem>()

                for (item in session.items) {
                    sendBytes(
                        connection,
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
                    val fileUrl = item.localUri?.takeIf { it.isNotBlank() }?.let { NSURL.URLWithString(it) }
                    val previewChunks =
                        if (
                            inlineText == null &&
                            fileUrl != null &&
                            isTextLikeFile(item.fileName, item.mimeType) &&
                            item.sizeBytes <= MAX_TEXT_PREVIEW_BYTES
                        ) {
                            mutableListOf<ByteArray>()
                        } else {
                            null
                        }
                    var previewBytesCount = 0

                    if (inlineText != null) {
                        val textBytes = inlineText.encodeToByteArray()
                        var offset = 0
                        while (offset < textBytes.size) {
                            val chunkLen = min(safeChunk, textBytes.size - offset)
                            val ok =
                                sendBytes(
                                    connection,
                                    PeerWireProtocol.encodeChunkFrame(
                                        itemId = item.id,
                                        chunkBytes = textBytes,
                                        length = chunkLen,
                                        startIndex = offset,
                                    ),
                                )
                            if (!ok) throw IllegalStateException("Connection dropped during transfer")
                            offset += chunkLen
                            sentForItem += chunkLen
                            totalSent += chunkLen
                            chunksSinceEmit++
                            if (chunksSinceEmit >= PROGRESS_EMIT_CHUNK_INTERVAL || offset >= textBytes.size) {
                                emit(
                                    OutgoingTransferEvent.Progress(
                                        ChunkProgress(
                                            itemId = item.id,
                                            bytesTransferred = sentForItem,
                                            throughputMbps = computeThroughputMbps(totalSent, startSec),
                                        ),
                                    ),
                                )
                                chunksSinceEmit = 0
                            }
                        }
                    } else if (fileUrl != null) {
                        val accessed = fileUrl.startAccessingSecurityScopedResource()
                        try {
                            val handle =
                                NSFileHandle.fileHandleForReadingFromURL(fileUrl, null)
                                    ?: throw IllegalStateException("Cannot open file ${item.fileName}")
                            try {
                                while (true) {
                                    val data = handle.readDataOfLength(safeChunk.toULong())
                                    val len = data.length.toInt()
                                    if (len <= 0) break
                                    val chunkBytes = data.toByteArray()
                                    val ok =
                                        sendBytes(
                                            connection,
                                            PeerWireProtocol.encodeChunkFrame(item.id, chunkBytes, len),
                                        )
                                    if (!ok) throw IllegalStateException("Connection dropped during transfer")
                                    if (previewChunks != null && previewBytesCount + len <= MAX_TEXT_PREVIEW_BYTES) {
                                        previewChunks.add(chunkBytes)
                                        previewBytesCount += len
                                    }
                                    sentForItem += len
                                    totalSent += len
                                    chunksSinceEmit++
                                    if (chunksSinceEmit >= PROGRESS_EMIT_CHUNK_INTERVAL) {
                                        emit(
                                            OutgoingTransferEvent.Progress(
                                                ChunkProgress(
                                                    itemId = item.id,
                                                    bytesTransferred = sentForItem.coerceAtMost(item.sizeBytes),
                                                    throughputMbps = computeThroughputMbps(totalSent, startSec),
                                                ),
                                            ),
                                        )
                                        chunksSinceEmit = 0
                                    }
                                }
                            } finally {
                                handle.closeFile()
                            }
                        } finally {
                            if (accessed) {
                                fileUrl.stopAccessingSecurityScopedResource()
                            }
                        }
                    } else {
                        while (sentForItem < item.sizeBytes) {
                            val remaining = item.sizeBytes - sentForItem
                            val chunkLen = min(safeChunk.toLong(), remaining).toInt()
                            val ok =
                                sendBytes(
                                    connection,
                                    PeerWireProtocol.encodeChunkFrame(item.id, samplePattern, chunkLen),
                                )
                            if (!ok) throw IllegalStateException("Connection dropped during transfer")
                            sentForItem += chunkLen
                            totalSent += chunkLen
                            chunksSinceEmit++
                            if (chunksSinceEmit >= PROGRESS_EMIT_CHUNK_INTERVAL || sentForItem >= item.sizeBytes) {
                                emit(
                                    OutgoingTransferEvent.Progress(
                                        ChunkProgress(
                                            itemId = item.id,
                                            bytesTransferred = sentForItem,
                                            throughputMbps = computeThroughputMbps(totalSent, startSec),
                                        ),
                                    ),
                                )
                                chunksSinceEmit = 0
                            }
                        }
                    }

                    sendBytes(
                        connection,
                        PeerWireProtocol.encodeControlFrame(
                            PeerWireProtocol.TYPE_FILE_END,
                            PeerWireProtocol.encodeJson(WireFileEnd(sessionId = sessionId, itemId = item.id)),
                        ),
                    )

                    val ackFrame = reader.readNextFrame()
                    if (ackFrame == null || ackFrame.first != PeerWireProtocol.TYPE_SESSION_ACK) {
                        throw IllegalStateException("Recipient disconnected before acknowledging ${item.fileName}")
                    }

                    emit(
                        OutgoingTransferEvent.Progress(
                            ChunkProgress(
                                itemId = item.id,
                                bytesTransferred = item.sizeBytes.coerceAtLeast(sentForItem),
                                throughputMbps = computeThroughputMbps(totalSent, startSec),
                            ),
                        ),
                    )
                    val capturedPreviewText =
                        previewChunks
                            ?.takeIf { it.isNotEmpty() }
                            ?.let(::mergeChunksToText)
                            ?.takeIf { it.isNotBlank() }
                    completedItems.add(
                        item.copy(
                            bytesTransferred = item.sizeBytes.coerceAtLeast(sentForItem),
                            textContent = item.textContent ?: capturedPreviewText,
                        ),
                    )
                }

                emit(OutgoingTransferEvent.Completed(completedItems))
            } catch (t: Throwable) {
                emit(
                    OutgoingTransferEvent.Terminated(
                        PeerOfferOutcome.Failed(t.message ?: "Transfer failed"),
                    ),
                )
            } finally {
                removeConnection(sessionId)
                nw_connection_cancel(connection)
            }
        }.flowOn(Dispatchers.Default)

    override suspend fun respondToOffer(
        sessionId: String,
        accept: Boolean,
        busy: Boolean,
        reason: String?,
    ) {
        getConnection(sessionId)?.decisionDeferred?.complete(
            IncomingDecision(accept = accept, busy = busy, reason = reason),
        )
    }

    override suspend fun cancelSession(
        sessionId: String,
        reason: String?,
    ) {
        val handle = removeConnection(sessionId) ?: return
        handle.decisionDeferred?.complete(IncomingDecision(accept = false, reason = reason))
        handle.connection?.let { conn ->
            sendBytes(
                conn,
                PeerWireProtocol.encodeControlFrame(
                    PeerWireProtocol.TYPE_CANCEL,
                    PeerWireProtocol.encodeJson(WireSessionCancel(sessionId, reason)),
                ),
            )
            nw_connection_cancel(conn)
        }
    }

    private suspend fun handleIncomingConnection(connection: nw_connection_t) {
        var sessionId: String? = null
        val frames = Channel<Pair<Byte, ByteArray>>(capacity = 16)
        val ready = connectAndAwaitReady(connection)
        if (!ready) {
            nw_connection_cancel(connection)
            return
        }

        val reader = NwFrameReader(connection)
        val readerJob =
            transportScope.launch {
                try {
                    while (isActive) {
                        val frame = reader.readNextFrame() ?: break
                        frames.send(frame)
                    }
                } catch (_: Throwable) {
                    // Closed
                } finally {
                    frames.close()
                }
            }

        try {
            val firstFrame = frames.receiveCatching().getOrNull() ?: return
            if (firstFrame.first != PeerWireProtocol.TYPE_OFFER) return

            val offer = PeerWireProtocol.decodeJson<WireTransferOffer>(firstFrame.second)
            val remoteEndpoint = nw_connection_copy_endpoint(connection)
            val remoteHost =
                remoteEndpoint
                    ?.let { nw_endpoint_copy_address_string(it)?.toKString() }
                    ?.takeIf { it.isNotBlank() }
                    ?: offer.senderName
            val session = offer.toIncomingSession(remoteHost = remoteHost)
            sessionId = session.sessionId

            val decisionDeferred = CompletableDeferred<IncomingDecision>()
            putConnection(
                session.sessionId,
                ConnectionHandle(connection = connection, decisionDeferred = decisionDeferred),
            )

            val nowMs = (NSDate().timeIntervalSince1970 * 1000.0).toLong()
            incomingEvents.emit(
                IncomingServerEvent.OfferReceived(
                    session = session,
                    verificationCode = offer.verificationCode,
                    expiresAtMs = nowMs + 45_000L,
                ),
            )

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
            sendBytes(
                connection,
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

            if (!decision.accept || decision.busy) return

            incomingEvents.emit(IncomingServerEvent.ReceiveStarted(session.sessionId))
            receiveSessionFiles(session, frames, connection)
        } catch (t: Throwable) {
            sessionId?.let {
                incomingEvents.emit(
                    IncomingServerEvent.ReceiveFailed(
                        sessionId = it,
                        message = t.message ?: "Failed receiving file",
                    ),
                )
            }
        } finally {
            readerJob.cancel()
            frames.close()
            sessionId?.let { removeConnection(it) }
            nw_connection_cancel(connection)
        }
    }

    private suspend fun receiveSessionFiles(
        session: TransferSession,
        frames: Channel<Pair<Byte, ByteArray>>,
        connection: nw_connection_t,
    ) {
        val savedItems = mutableListOf<TransferItem>()
        val itemsById = session.items.associateBy { it.id }
        val startSec = NSDate().timeIntervalSince1970
        var totalReceived = 0L

        var currentHandle: NSFileHandle? = null
        var currentDestUrl: NSURL? = null
        var currentInlineChunks: MutableList<ByteArray>? = null
        var currentPreviewChunks: MutableList<ByteArray>? = null
        var currentPreviewBytes = 0
        var currentItem: TransferItem? = null
        var currentBytes = 0L
        var chunksSinceEmit = 0

        try {
            for ((type, payload) in frames) {
                when (type) {
                    PeerWireProtocol.TYPE_CANCEL -> {
                        currentHandle?.closeFile()
                        currentDestUrl?.let { NSFileManager.defaultManager.removeItemAtURL(it, null) }
                        incomingEvents.emit(
                            IncomingServerEvent.RemoteCancelled(
                                sessionId = session.sessionId,
                                reason = "${session.peer.name} cancelled the transfer",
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
                        val isInlineText =
                            (baseItem.kind == TransferItemKind.TEXT || baseItem.kind == TransferItemKind.LINK) &&
                                baseItem.sizeBytes <= PeerWireProtocol.MAX_INLINE_TEXT_BYTES
                        if (isInlineText) {
                            currentHandle = null
                            currentDestUrl = null
                            currentInlineChunks = mutableListOf()
                            currentPreviewChunks = null
                        } else {
                            val (url, handle) = openIncomingFile(baseItem.fileName)
                            currentDestUrl = url
                            currentHandle = handle
                            currentInlineChunks = null
                            currentPreviewChunks =
                                if (
                                    isTextLikeFile(baseItem.fileName, baseItem.mimeType) &&
                                    baseItem.sizeBytes <= MAX_TEXT_PREVIEW_BYTES
                                ) {
                                    mutableListOf()
                                } else {
                                    null
                                }
                        }
                        currentPreviewBytes = 0
                        currentItem = baseItem
                        currentBytes = 0L
                        chunksSinceEmit = 0
                    }

                    PeerWireProtocol.TYPE_FILE_CHUNK -> {
                        val (itemId, bytes) = PeerWireProtocol.decodeChunkPayload(payload)
                        val inlineChunks = currentInlineChunks
                        if (inlineChunks != null) {
                            if (currentBytes + bytes.size <= PeerWireProtocol.MAX_INLINE_TEXT_BYTES) {
                                inlineChunks.add(bytes)
                            }
                        } else {
                            val handle = currentHandle ?: continue
                            handle.writeData(bytes.toNSData())
                            currentPreviewChunks?.let { preview ->
                                if (currentPreviewBytes + bytes.size <= MAX_TEXT_PREVIEW_BYTES) {
                                    preview.add(bytes)
                                    currentPreviewBytes += bytes.size
                                }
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
                                            throughputMbps = computeThroughputMbps(totalReceived, startSec),
                                        ),
                                ),
                            )
                            chunksSinceEmit = 0
                        }
                    }

                    PeerWireProtocol.TYPE_FILE_END -> {
                        val end = PeerWireProtocol.decodeJson<WireFileEnd>(payload)
                        currentHandle?.closeFile()
                        currentHandle = null
                        val savedUrl = currentDestUrl?.absoluteString
                        currentDestUrl = null
                        val inlineText = currentInlineChunks?.let(::mergeChunksToText)
                        currentInlineChunks = null
                        val previewText =
                            currentPreviewChunks
                                ?.takeIf { it.isNotEmpty() }
                                ?.let(::mergeChunksToText)
                                ?.takeIf { it.isNotBlank() }
                        currentPreviewChunks = null
                        currentPreviewBytes = 0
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
                                            throughputMbps = computeThroughputMbps(totalReceived, startSec),
                                        ),
                                ),
                            )
                            savedItems.add(
                                item.copy(
                                    bytesTransferred = finalBytes,
                                    localUri = savedUrl,
                                    textContent = inlineText ?: previewText ?: item.textContent,
                                ),
                            )
                        }
                        sendBytes(
                            connection,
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
        } catch (t: Throwable) {
            currentHandle?.closeFile()
            currentDestUrl?.let { NSFileManager.defaultManager.removeItemAtURL(it, null) }
            throw t
        }
    }

    private fun openIncomingFile(fileName: String): Pair<NSURL, NSFileHandle> {
        val safeName = sanitizeReceivedFileName(fileName)
        val manager = NSFileManager.defaultManager
        val docs =
            manager.URLsForDirectory(NSDocumentDirectory, NSUserDomainMask).firstOrNull() as? NSURL
                ?: throw IllegalStateException("Documents directory unavailable")
        val sendriftDir = docs.URLByAppendingPathComponent("Sendrift", isDirectory = true)!!
        manager.createDirectoryAtURL(sendriftDir, withIntermediateDirectories = true, attributes = null, error = null)

        val destUrl = resolveUniqueUrl(manager, sendriftDir, safeName)
        manager.createFileAtPath(destUrl.path!!, contents = null, attributes = null)
        val handle =
            NSFileHandle.fileHandleForWritingToURL(destUrl, null)
                ?: throw IllegalStateException("Cannot open file for writing: $safeName")
        return destUrl to handle
    }

    private fun resolveUniqueUrl(
        manager: NSFileManager,
        dir: NSURL,
        fileName: String,
    ): NSURL {
        val candidate = dir.URLByAppendingPathComponent(fileName)!!
        val candidatePath = candidate.path
        if (candidatePath != null && !manager.fileExistsAtPath(candidatePath)) return candidate
        val base = fileName.substringBeforeLast('.', fileName)
        val ext = fileName.substringAfterLast('.', "")
        var index = 1
        while (true) {
            val nextName = if (ext.isNotEmpty()) "$base ($index).$ext" else "$base ($index)"
            val nextUrl = dir.URLByAppendingPathComponent(nextName)!!
            val nextPath = nextUrl.path
            if (nextPath != null && !manager.fileExistsAtPath(nextPath)) return nextUrl
            index++
        }
    }

    private fun createTcpParameters(): platform.Network.nw_parameters_t {
        val params = nw_parameters_create()
        val stack = nw_parameters_copy_default_protocol_stack(params)
        nw_protocol_stack_set_transport_protocol(stack, nw_tcp_create_options())
        nw_parameters_set_include_peer_to_peer(params, true)
        return params
    }

    private suspend fun connectAndAwaitReady(connection: nw_connection_t): Boolean =
        withTimeoutOrNull(5_000.milliseconds) {
            suspendCancellableCoroutine { cont ->
                nw_connection_set_queue(connection, queue)
                nw_connection_set_state_changed_handler(connection) { state, _ ->
                    when (state) {
                        nw_connection_state_ready -> if (cont.isActive) cont.resume(true)
                        nw_connection_state_failed,
                        nw_connection_state_cancelled,
                        -> if (cont.isActive) cont.resume(false)
                        else -> Unit
                    }
                }
                nw_connection_start(connection)
            }
        } ?: false

    private suspend fun sendBytes(
        connection: nw_connection_t,
        bytes: ByteArray,
    ): Boolean =
        suspendCancellableCoroutine { cont ->
            val dispatchData =
                bytes.usePinned { pinned ->
                    dispatch_data_create(pinned.addressOf(0), bytes.size.toULong(), queue, null)
                }
            nw_connection_send(
                connection,
                dispatchData,
                frameMessageContext,
                true,
            ) { error ->
                if (cont.isActive) {
                    cont.resume(error == null)
                }
            }
        }

    private class NwFrameReader(
        private val connection: nw_connection_t,
    ) {
        private var buffer = ByteArray(0)

        suspend fun readNextFrame(): Pair<Byte, ByteArray>? {
            val header = readExact(4) ?: return null
            val length = PeerWireProtocol.readIntBigEndian(header, 0)
            if (length <= 0 || length > PeerWireProtocol.MAX_FRAME_BYTES) {
                throw IllegalStateException("Invalid frame length: $length")
            }
            val body = readExact(length) ?: return null
            val type = body[0]
            val payload = body.copyOfRange(1, body.size)
            return type to payload
        }

        private suspend fun readExact(count: Int): ByteArray? {
            while (buffer.size < count) {
                val chunk = receiveChunk() ?: return null
                if (chunk.isEmpty()) return null
                buffer += chunk
            }
            val result = buffer.copyOfRange(0, count)
            buffer = buffer.copyOfRange(count, buffer.size)
            return result
        }

        private suspend fun receiveChunk(): ByteArray? =
            suspendCancellableCoroutine { cont ->
                nw_connection_receive(connection, 1u, 65_536u) { content, _, isComplete, error ->
                    if (!cont.isActive) return@nw_connection_receive
                    if (error != null) {
                        cont.resume(null)
                        return@nw_connection_receive
                    }
                    if (content == null) {
                        if (isComplete) cont.resume(null) else cont.resume(ByteArray(0))
                        return@nw_connection_receive
                    }
                    val totalSize = dispatch_data_get_size(content).toInt()
                    val out = ByteArray(totalSize)
                    var offset = 0
                    dispatch_data_apply(content) { _, _, bufPtr, size ->
                        if (bufPtr != null && size > 0uL) {
                            val len = size.toInt()
                            out.usePinned { pinned ->
                                memcpy(pinned.addressOf(offset), bufPtr, size)
                            }
                            offset += len
                        }
                        true
                    }
                    cont.resume(if (out.isEmpty() && isComplete) null else out)
                }
            }
    }

    private fun ByteArray.toNSData(): NSData =
        usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = size.toULong())
        }

    private fun NSData.toByteArray(): ByteArray {
        val len = length.toInt()
        if (len == 0) return ByteArray(0)
        val out = ByteArray(len)
        val src = bytes ?: return ByteArray(0)
        out.usePinned { pinned ->
            memcpy(pinned.addressOf(0), src, len.toULong())
        }
        return out
    }

    private fun mergeChunksToText(chunks: List<ByteArray>): String {
        val totalLen = chunks.sumOf { it.size }
        val merged = ByteArray(totalLen)
        var offset = 0
        for (chunk in chunks) {
            chunk.copyInto(merged, destinationOffset = offset)
            offset += chunk.size
        }
        return merged.decodeToString()
    }

    private fun computeThroughputMbps(
        bytes: Long,
        startSec: Double,
    ): Double {
        val elapsed = (NSDate().timeIntervalSince1970 - startSec).coerceAtLeast(0.001)
        return (bytes / (1024.0 * 1024.0)) / elapsed
    }

    private companion object {
        const val PROGRESS_EMIT_CHUNK_INTERVAL = 4
    }
}
