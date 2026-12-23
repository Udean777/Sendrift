package id.sendrift.com.features.transfer.data

import id.sendrift.com.core.time.currentTimeMillis
import id.sendrift.com.features.transfer.data.PeerWireProtocol.decodeJson
import id.sendrift.com.features.transfer.data.PeerWireProtocol.encodeChunkFrame
import id.sendrift.com.features.transfer.data.PeerWireProtocol.encodeControlFrame
import id.sendrift.com.features.transfer.data.PeerWireProtocol.encodeJson
import id.sendrift.com.features.transfer.domain.ChunkProgress
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.MAX_TEXT_PREVIEW_BYTES
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.PeerOfferOutcome
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.isTextLikeFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal class PeerFrame(
    val type: Byte,
    val payload: ByteArray,
)

internal class PeerRemoteCancelledException(
    message: String?,
) : Exception(message)

internal class PeerDisconnectException(
    message: String,
) : Exception(message)

internal interface PeerFrameTransport {
    suspend fun sendFrame(frameBytes: ByteArray)

    suspend fun receiveFrame(): PeerFrame?

    suspend fun sendCancel(
        sessionId: String,
        reason: String?,
    )

    fun remoteHost(): String

    suspend fun close()
}

internal interface OutgoingItemReader {
    suspend fun readChunk(
        buffer: ByteArray,
        maxBytes: Int,
    ): Int

    suspend fun close()
}

internal data class IncomingTargetResult(
    val savedUri: String? = null,
    val savedFileName: String? = null,
)

internal interface IncomingItemTarget {
    suspend fun writeChunk(bytes: ByteArray)

    suspend fun commit(): IncomingTargetResult

    suspend fun abort()
}

internal interface PlatformTransferStorage {
    suspend fun openOutgoingReader(item: TransferItem): OutgoingItemReader

    suspend fun openIncomingTarget(item: TransferItem): IncomingItemTarget
}

internal class PeerWireSessionRunner(
    private val identity: LocalDeviceIdentity,
    private val storage: PlatformTransferStorage,
    private val ioTimeoutMs: Long = DEFAULT_IO_TIMEOUT_MS,
    private val progressEmitIntervalChunks: Int = DEFAULT_PROGRESS_EMIT_INTERVAL_CHUNKS,
    private val clockMs: () -> Long = ::currentTimeMillis,
    private val identityProvider: () -> LocalDeviceIdentity = { identity },
) {
    fun runOutgoing(
        session: TransferSession,
        verificationCode: String,
        approvalTimeoutMs: Long,
        chunkSizeBytes: Int,
        listeningPortProvider: suspend () -> Int,
        openTransport: suspend () -> PeerFrameTransport,
        onRegister: suspend (String, PeerFrameTransport) -> Unit,
        onUnregister: suspend (String, PeerFrameTransport) -> Unit,
    ): Flow<OutgoingTransferEvent> =
        flow {
            require(chunkSizeBytes in 1..(PeerWireProtocol.MAX_FRAME_BYTES - 1029)) {
                "Invalid chunk size: $chunkSizeBytes"
            }
            val senderPort = listeningPortProvider()
            val transport = openTransport()
            var registered = false
            try {
                onRegister(session.sessionId, transport)
                registered = true
                val currentIdentity = identityProvider()
                val offer =
                    session.toWireOffer(
                        senderId = currentIdentity.id,
                        senderName = currentIdentity.name,
                        senderOs = currentIdentity.os,
                        senderPort = senderPort,
                        verificationCode = verificationCode,
                    )
                transport.sendFrame(controlFrame(PeerWireProtocol.TYPE_OFFER, offer))
                emit(OutgoingTransferEvent.WaitingForApproval)

                val timedApproval =
                    withTimeoutOrNull(approvalTimeoutMs.milliseconds) {
                        Result.success(transport.receiveFrame())
                    }
                if (timedApproval == null) {
                    transport.sendCancel(session.sessionId, "Request timed out")
                    emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.TimedOut))
                    return@flow
                }
                val approvalResult =
                    timedApproval.getOrNull()
                        ?: throw PeerDisconnectException("Peer disconnected before responding")

                approvalResult.throwIfCancelled(session.sessionId)
                if (approvalResult.type != PeerWireProtocol.TYPE_RESPONSE) {
                    emit(
                        OutgoingTransferEvent.Terminated(
                            PeerOfferOutcome.Failed("Unexpected handshake response (${approvalResult.type})"),
                        ),
                    )
                    return@flow
                }

                val response = decodeJson<WireOfferResponse>(approvalResult.payload)
                require(response.sessionId == session.sessionId) { "Unexpected offer response" }
                val rejectionOutcome =
                    when (response.decision) {
                        PeerWireProtocol.DECISION_ACCEPTED -> null
                        PeerWireProtocol.DECISION_DECLINED -> PeerOfferOutcome.Declined(response.reason)
                        PeerWireProtocol.DECISION_BUSY -> PeerOfferOutcome.Busy(response.reason)
                        else -> PeerOfferOutcome.Failed("Invalid offer response: ${response.decision}")
                    }
                if (rejectionOutcome != null) {
                    emit(OutgoingTransferEvent.Terminated(rejectionOutcome))
                    return@flow
                }

                emit(OutgoingTransferEvent.PeerAccepted)
                val completedItems =
                    streamOutgoingItems(
                        session = session,
                        transport = transport,
                        chunkSizeBytes = chunkSizeBytes,
                        emitProgress = { emit(OutgoingTransferEvent.Progress(it)) },
                    )
                emit(OutgoingTransferEvent.Completed(completedItems))
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable) {
                    transport.sendCancel(session.sessionId, "Cancelled by user")
                }
                throw cancelled
            } catch (failure: Throwable) {
                val outcome =
                    when (failure) {
                        is PeerRemoteCancelledException, is PeerDisconnectException -> PeerOfferOutcome.Cancelled
                        else -> PeerOfferOutcome.Failed(failure.message ?: "Connection failed")
                    }
                emit(OutgoingTransferEvent.Terminated(outcome))
            } finally {
                withContext(NonCancellable) {
                    if (registered) onUnregister(session.sessionId, transport)
                    transport.close()
                }
            }
        }

    suspend fun handleIncoming(
        transport: PeerFrameTransport,
        approvalTimeoutMs: Long,
        isBusyOrStopping: () -> Boolean,
        onRegisterSession: suspend (String, CompletableDeferred<WireOfferResponse>) -> Boolean,
        onUnregisterSession: suspend (String) -> Unit,
        emitEvent: suspend (IncomingServerEvent) -> Unit,
    ) = coroutineScope {
        var sessionId: String? = null
        val frames = Channel<PeerFrame>(capacity = 16)
        val readerJob =
            launch {
                try {
                    while (isActive) {
                        val frame = transport.receiveFrame() ?: break
                        frames.send(frame)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (failure: Throwable) {
                    frames.close(failure)
                } finally {
                    frames.close()
                }
            }

        try {
            val firstResult =
                withTimeoutOrNull(ioTimeoutMs.milliseconds) {
                    frames.receiveCatching()
                } ?: return@coroutineScope
            firstResult.exceptionOrNull()?.let { throw it }
            val first = firstResult.getOrNull() ?: return@coroutineScope
            if (first.type != PeerWireProtocol.TYPE_OFFER) return@coroutineScope

            val offer = decodeJson<WireTransferOffer>(first.payload)
            require(offer.isValid()) { "Invalid transfer offer" }

            val session = offer.toIncomingSession(transport.remoteHost())
            val decisionDeferred = CompletableDeferred<WireOfferResponse>()
            if (isBusyOrStopping() || !onRegisterSession(session.sessionId, decisionDeferred)) {
                val busy =
                    WireOfferResponse(
                        sessionId = session.sessionId,
                        decision = PeerWireProtocol.DECISION_BUSY,
                        reason = "Session already exists",
                    )
                transport.sendFrame(controlFrame(PeerWireProtocol.TYPE_RESPONSE, busy))
                return@coroutineScope
            }

            sessionId = session.sessionId
            val expiresAtMs = clockMs() + approvalTimeoutMs
            emitEvent(
                IncomingServerEvent.OfferReceived(
                    session = session,
                    verificationCode = offer.verificationCode,
                    expiresAtMs = expiresAtMs,
                ),
            )

            val reply =
                withTimeoutOrNull(approvalTimeoutMs.milliseconds) {
                    select {
                        decisionDeferred.onAwait { it }
                        frames.onReceiveCatching { result ->
                            result.exceptionOrNull()?.let { throw it }
                            val frame =
                                result.getOrNull()
                                    ?: throw PeerDisconnectException("${session.peer.name} cancelled the request")
                            frame.throwIfCancelled(session.sessionId)
                            throw IllegalStateException("Unexpected frame before approval: ${frame.type}")
                        }
                    }
                } ?: WireOfferResponse(
                    sessionId = session.sessionId,
                    decision = PeerWireProtocol.DECISION_DECLINED,
                    reason = "Request expired",
                )

            transport.sendFrame(controlFrame(PeerWireProtocol.TYPE_RESPONSE, reply))
            if (reply.decision != PeerWireProtocol.DECISION_ACCEPTED) {
                return@coroutineScope
            }

            emitEvent(IncomingServerEvent.ReceiveStarted(session.sessionId))
            val savedItems =
                receiveSessionItems(
                    session = session,
                    frames = frames,
                    transport = transport,
                    emitProgress = { emitEvent(IncomingServerEvent.ReceiveProgress(session.sessionId, it)) },
                )
            emitEvent(IncomingServerEvent.ReceiveCompleted(session.sessionId, savedItems))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            sessionId?.let { id ->
                val event =
                    when (failure) {
                        is PeerRemoteCancelledException, is PeerDisconnectException ->
                            IncomingServerEvent.RemoteCancelled(id, failure.message)

                        else ->
                            IncomingServerEvent.ReceiveFailed(id, failure.message ?: "Unable to receive files")
                    }
                emitEvent(event)
            }
        } finally {
            withContext(NonCancellable) {
                transport.close()
                readerJob.cancelAndJoin()
                frames.close()
                sessionId?.let { onUnregisterSession(it) }
            }
        }
    }

    private suspend fun streamOutgoingItems(
        session: TransferSession,
        transport: PeerFrameTransport,
        chunkSizeBytes: Int,
        emitProgress: suspend (ChunkProgress) -> Unit,
    ): List<TransferItem> {
        val startedAt = TimeSource.Monotonic.markNow()
        val buffer = ByteArray(chunkSizeBytes.coerceAtLeast(MIN_CHUNK_BYTES))
        var totalSent = 0L
        val completedItems = mutableListOf<TransferItem>()

        for (item in session.items) {
            val startFrame =
                WireFileStart(
                    sessionId = session.sessionId,
                    itemId = item.id,
                    fileName = item.fileName,
                    mimeType = item.mimeType,
                    sizeBytes = item.sizeBytes,
                    kind = item.kind,
                )
            transport.sendFrame(controlFrame(PeerWireProtocol.TYPE_FILE_START, startFrame))

            val inlineText = item.textContent
            val capturePreview =
                inlineText == null &&
                    isTextLikeFile(item.fileName, item.mimeType) &&
                    item.sizeBytes <= MAX_TEXT_PREVIEW_BYTES
            val previewBuffer = if (capturePreview) ByteChunkCollector(MAX_TEXT_PREVIEW_BYTES.toInt()) else null

            var sentForItem = 0L
            var chunksSinceEmit = 0

            suspend fun emitChunkProgressIfNeeded(
                bytesTransferred: Long,
                force: Boolean,
            ) {
                chunksSinceEmit++
                if (chunksSinceEmit >= progressEmitIntervalChunks || force) {
                    emitProgress(
                        ChunkProgress(
                            itemId = item.id,
                            bytesTransferred = bytesTransferred,
                            throughputBytesPerSecond = computeThroughputBytesPerSecond(totalSent, startedAt),
                        ),
                    )
                    chunksSinceEmit = 0
                }
            }

            val hasher = StreamingSha256()
            if (inlineText != null) {
                val textBytes = inlineText.encodeToByteArray()
                var offset = 0
                while (offset < textBytes.size) {
                    val chunkLen = min(buffer.size, textBytes.size - offset)
                    hasher.update(textBytes, offset, offset + chunkLen)
                    transport.sendFrame(
                        encodeChunkFrame(
                            itemId = item.id,
                            chunkBytes = textBytes,
                            length = chunkLen,
                            startIndex = offset,
                        ),
                    )
                    offset += chunkLen
                    sentForItem += chunkLen
                    totalSent += chunkLen
                    emitChunkProgressIfNeeded(bytesTransferred = sentForItem, force = offset >= textBytes.size)
                }
            } else {
                val reader = storage.openOutgoingReader(item)
                try {
                    while (sentForItem < item.sizeBytes) {
                        val toRead = min(buffer.size.toLong(), item.sizeBytes - sentForItem).toInt()
                        val read = reader.readChunk(buffer, toRead)
                        check(read > 0) { "${item.fileName} changed during transfer" }
                        hasher.update(buffer, 0, read)
                        transport.sendFrame(encodeChunkFrame(item.id, buffer, read))
                        previewBuffer?.append(buffer, read)
                        sentForItem += read
                        totalSent += read
                        emitChunkProgressIfNeeded(
                            bytesTransferred = sentForItem.coerceAtMost(item.sizeBytes),
                            force = sentForItem >= item.sizeBytes,
                        )
                    }
                    check(reader.readChunk(buffer, 1) <= 0) { "${item.fileName} changed during transfer" }
                } finally {
                    withContext(NonCancellable) {
                        reader.close()
                    }
                }
            }

            transport.sendFrame(
                controlFrame(PeerWireProtocol.TYPE_FILE_END, WireFileEnd(session.sessionId, item.id, hasher.digestHex())),
            )

            val ack =
                withTimeoutOrNull(ioTimeoutMs.milliseconds) {
                    transport.receiveFrame()
                } ?: throw IllegalStateException("Recipient did not acknowledge ${item.fileName}")
            ack.throwIfCancelled(session.sessionId)
            require(ack.type == PeerWireProtocol.TYPE_SESSION_ACK) {
                "Expected file acknowledgement"
            }
            val received = decodeJson<WireSessionAck>(ack.payload)
            require(received.sessionId == session.sessionId && received.bytesReceived == item.sizeBytes) {
                "Recipient acknowledged an unexpected byte count or session"
            }

            val finalBytes = item.sizeBytes.coerceAtLeast(sentForItem)
            if (finalBytes == 0L) {
                emitProgress(
                    ChunkProgress(
                        itemId = item.id,
                        bytesTransferred = 0L,
                        throughputBytesPerSecond = computeThroughputBytesPerSecond(totalSent, startedAt),
                    ),
                )
            }
            completedItems.add(
                item.copy(
                    bytesTransferred = finalBytes,
                    textContent = inlineText ?: previewBuffer?.decodeTextOrNull() ?: item.textContent,
                ),
            )
        }

        return completedItems
    }

    private suspend fun receiveSessionItems(
        session: TransferSession,
        frames: Channel<PeerFrame>,
        transport: PeerFrameTransport,
        emitProgress: suspend (ChunkProgress) -> Unit,
    ): List<TransferItem> {
        val startedAt = TimeSource.Monotonic.markNow()
        var totalReceived = 0L
        val savedItems = mutableListOf<TransferItem>()

        for (offerItem in session.items) {
            val startFrame = frames.nextFrame(session.sessionId, ioTimeoutMs)
            require(startFrame.type == PeerWireProtocol.TYPE_FILE_START) { "Expected file start" }
            val start = decodeJson<WireFileStart>(startFrame.payload)
            require(
                start.sessionId == session.sessionId &&
                    start.itemId == offerItem.id &&
                    start.sizeBytes == offerItem.sizeBytes &&
                    start.kind == offerItem.kind &&
                    start.resumeOffset == 0L,
            ) {
                "File metadata differs from the offer"
            }

            val item = offerItem
            val isInlineText =
                (item.kind == TransferItemKind.TEXT || item.kind == TransferItemKind.LINK) &&
                    item.sizeBytes <= PeerWireProtocol.MAX_INLINE_TEXT_BYTES

            val inlineCollector =
                if (isInlineText) ByteChunkCollector(PeerWireProtocol.MAX_INLINE_TEXT_BYTES.toInt()) else null
            val previewCollector =
                if (
                    !isInlineText &&
                    isTextLikeFile(item.fileName, item.mimeType) &&
                    item.sizeBytes <= MAX_TEXT_PREVIEW_BYTES
                ) {
                    ByteChunkCollector(MAX_TEXT_PREVIEW_BYTES.toInt())
                } else {
                    null
                }
            val target =
                if (isInlineText) {
                    null
                } else {
                    // Keep ownership of the result even if cancellation arrives during the platform dispatcher hop.
                    withContext(NonCancellable) { storage.openIncomingTarget(item) }
                }

            var receivedForItem = 0L
            var chunksSinceEmit = 0
            val incomingHasher = StreamingSha256()
            try {
                while (true) {
                    val frame = frames.nextFrame(session.sessionId, ioTimeoutMs)
                    if (frame.type == PeerWireProtocol.TYPE_FILE_END) {
                        val end = decodeJson<WireFileEnd>(frame.payload)
                        require(
                            end.sessionId == session.sessionId &&
                                end.itemId == item.id &&
                                receivedForItem == item.sizeBytes,
                        ) {
                            "File ended before the expected bytes arrived"
                        }
                        if (end.sha256 != null) {
                            check(incomingHasher.digestHex().equals(end.sha256, ignoreCase = true)) {
                                "File integrity check failed for ${item.fileName}"
                            }
                        }
                        break
                    }
                    require(frame.type == PeerWireProtocol.TYPE_FILE_CHUNK) { "Expected file chunk" }
                    val (chunkItemId, bytes) = PeerWireProtocol.decodeChunkPayload(frame.payload)
                    require(
                        chunkItemId == item.id &&
                            bytes.isNotEmpty() &&
                            bytes.size <= item.sizeBytes - receivedForItem,
                    ) {
                        "Invalid chunk for ${item.fileName}"
                    }

                    incomingHasher.update(bytes)
                    if (inlineCollector != null) {
                        inlineCollector.append(bytes, bytes.size)
                    } else {
                        target?.writeChunk(bytes)
                        previewCollector?.append(bytes, bytes.size)
                    }
                    receivedForItem += bytes.size
                    totalReceived += bytes.size
                    chunksSinceEmit++
                    if (chunksSinceEmit >= progressEmitIntervalChunks || receivedForItem >= item.sizeBytes) {
                        emitProgress(
                            ChunkProgress(
                                itemId = item.id,
                                bytesTransferred = receivedForItem,
                                throughputBytesPerSecond = computeThroughputBytesPerSecond(totalReceived, startedAt),
                            ),
                        )
                        chunksSinceEmit = 0
                    }
                }

                val commitResult = target?.commit()
                val textContent =
                    inlineCollector?.decodeText(allowEmpty = true)
                        ?: previewCollector?.decodeTextOrNull()
                        ?: item.textContent
                transport.sendFrame(
                    controlFrame(
                        PeerWireProtocol.TYPE_SESSION_ACK,
                        WireSessionAck(session.sessionId, receivedForItem),
                    ),
                )
                savedItems.add(
                    item.copy(
                        fileName = commitResult?.savedFileName ?: item.fileName,
                        localUri = commitResult?.savedUri,
                        bytesTransferred = receivedForItem,
                        textContent = textContent,
                    ),
                )
            } catch (failure: Throwable) {
                try {
                    withContext(NonCancellable) {
                        target?.abort()
                    }
                } catch (cleanupFailure: Throwable) {
                    if (cleanupFailure !== failure) failure.addSuppressed(cleanupFailure)
                }
                throw failure
            }
        }

        return savedItems
    }

    private class ByteChunkCollector(
        private val maxBytes: Int,
    ) {
        private val chunks = mutableListOf<ByteArray>()
        private var totalBytes = 0

        fun append(
            bytes: ByteArray,
            length: Int,
        ) {
            if (length <= 0 || totalBytes + length > maxBytes) return
            chunks.add(bytes.copyOfRange(0, length))
            totalBytes += length
        }

        fun decodeTextOrNull(): String? = decodeText(allowEmpty = false)?.takeIf { it.isNotBlank() }

        fun decodeText(allowEmpty: Boolean): String? {
            if (totalBytes == 0 && !allowEmpty) return null
            val merged = ByteArray(totalBytes)
            var offset = 0
            for (chunk in chunks) {
                chunk.copyInto(merged, destinationOffset = offset)
                offset += chunk.size
            }
            return merged.decodeToString()
        }
    }

    companion object {
        const val DEFAULT_IO_TIMEOUT_MS = 30_000L
        const val DEFAULT_PROGRESS_EMIT_INTERVAL_CHUNKS = 4
        private const val MIN_CHUNK_BYTES = 4096

        internal inline fun <reified T> controlFrame(
            type: Byte,
            value: T,
        ): ByteArray = encodeControlFrame(type, encodeJson(value))

        internal fun PeerFrame.throwIfCancelled(sessionId: String) {
            if (type == PeerWireProtocol.TYPE_CANCEL) {
                val cancel = decodeJson<WireSessionCancel>(payload)
                require(cancel.sessionId == sessionId) { "Unexpected cancellation session" }
                throw PeerRemoteCancelledException(cancel.reason ?: "Peer cancelled transfer")
            }
        }

        private suspend fun Channel<PeerFrame>.nextFrame(
            sessionId: String,
            ioTimeoutMs: Long,
        ): PeerFrame {
            val result =
                withTimeoutOrNull(ioTimeoutMs.milliseconds) {
                    receiveCatching()
                } ?: throw IllegalStateException("File transfer timed out")
            result.exceptionOrNull()?.let { throw it }
            val frame =
                result.getOrNull()
                    ?: throw IllegalStateException("Connection closed before all files were received")
            frame.throwIfCancelled(sessionId)
            return frame
        }

        private fun computeThroughputBytesPerSecond(
            totalBytes: Long,
            startedAt: TimeMark,
        ): Long {
            val elapsedSec =
                (startedAt.elapsedNow().inWholeNanoseconds.coerceAtLeast(1_000_000L)) / 1_000_000_000.0
            return (totalBytes / elapsedSec).toLong().coerceAtLeast(0L)
        }
    }
}
