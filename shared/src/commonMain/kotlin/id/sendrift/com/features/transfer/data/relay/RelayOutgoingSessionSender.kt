package id.sendrift.com.features.transfer.data.relay

import id.sendrift.com.features.transfer.data.PlatformTransferStorage
import id.sendrift.com.features.transfer.data.RELAY_CHUNK_SIZE_BYTES
import id.sendrift.com.features.transfer.data.RELAY_FLOW_WINDOW_BYTES
import id.sendrift.com.features.transfer.data.WebRelayProtocol
import id.sendrift.com.features.transfer.data.WebWireCancel
import id.sendrift.com.features.transfer.data.WebWireFileEvent
import id.sendrift.com.features.transfer.data.WebWireOffer
import id.sendrift.com.features.transfer.data.WebWireProgressAck
import id.sendrift.com.features.transfer.data.WebWireResponse
import id.sendrift.com.features.transfer.data.WebWireSessionAck
import id.sendrift.com.features.transfer.data.toWebWireMeta
import id.sendrift.com.features.transfer.domain.ChunkProgress
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.PeerOfferOutcome
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal class RelayProgressThrottle(
    private val intervalMs: Long = DEFAULT_PROGRESS_EMIT_INTERVAL_MS,
) {
    private var lastEmitMs: Long = 0L

    fun maybeCreateProgress(
        itemId: String,
        itemBytesTransferred: Long,
        totalBytesTransferred: Long,
        elapsedMs: Long,
        forceEmit: Boolean,
    ): ChunkProgress? {
        if (!forceEmit && lastEmitMs != 0L && elapsedMs - lastEmitMs < intervalMs) {
            return null
        }
        lastEmitMs = elapsedMs.coerceAtLeast(1L)
        val elapsedSec = elapsedMs.coerceAtLeast(1L) / 1000.0
        val throughput = (totalBytesTransferred / elapsedSec).toLong().coerceAtLeast(0L)
        return ChunkProgress(
            itemId = itemId,
            bytesTransferred = itemBytesTransferred,
            throughputBytesPerSecond = throughput,
        )
    }

    companion object {
        const val DEFAULT_PROGRESS_EMIT_INTERVAL_MS = 100L
    }
}

internal class RelayOutgoingSessionSender(
    private val identity: LocalDeviceIdentity,
    private val storage: PlatformTransferStorage,
    private val transport: RelayTransportLink,
    private val sessionMutex: Mutex = Mutex(),
    private val stallAckTimeoutMs: Long = DEFAULT_STALL_ACK_TIMEOUT_MS,
    private val flowWindowBytes: Long = RELAY_FLOW_WINDOW_BYTES,
    private val progressEmitIntervalMs: Long = RelayProgressThrottle.DEFAULT_PROGRESS_EMIT_INTERVAL_MS,
    private val identityProvider: () -> LocalDeviceIdentity = { identity },
) {
    private val json = WebRelayProtocol.json

    private var outgoingResponseWaiter: Pair<String, CompletableDeferred<WebWireResponse>>? = null
    private var outgoingAckWaiter: Pair<String, CompletableDeferred<Unit>>? = null
    private var outgoingFlowTracker: OutgoingFlowTracker? = null
    private var outgoingCancelledSessionId: String? = null
    private var outgoingPeer: Pair<String, String>? = null
    private var awaitingFinalAck = false

    fun hasActiveSessionLocked(): Boolean = outgoingResponseWaiter != null || outgoingAckWaiter != null

    fun sendOfferAndStream(
        session: TransferSession,
        verificationCode: String,
        approvalTimeoutMs: Long,
        chunkSizeBytes: Int,
    ): Flow<OutgoingTransferEvent> =
        flow {
            val remotePeerId =
                WebRelayProtocol.extractRelayPeerId(session.peer.host)
                    ?: run {
                        emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Failed("Invalid Web peer address")))
                        return@flow
                    }

            emit(OutgoingTransferEvent.WaitingForApproval)
            val responseDeferred = CompletableDeferred<WebWireResponse>()
            val ackDeferred = CompletableDeferred<Unit>()
            sessionMutex.withLock {
                outgoingCancelledSessionId = null
                outgoingPeer = session.sessionId to remotePeerId
                outgoingResponseWaiter = session.sessionId to responseDeferred
                outgoingAckWaiter = session.sessionId to ackDeferred
            }

            try {
                val response = awaitOfferApproval(session, remotePeerId, verificationCode, approvalTimeoutMs, responseDeferred)
                if (response == null) return@flow

                val startMark = TimeSource.Monotonic.markNow()
                val flowTracker =
                    OutgoingFlowTracker(
                        sessionId = session.sessionId,
                        startMark = startMark,
                        itemSizes = session.items.associate { it.id to it.sizeBytes },
                        progressThrottle = RelayProgressThrottle(progressEmitIntervalMs),
                    )
                sessionMutex.withLock {
                    outgoingFlowTracker = flowTracker
                }

                val streamContext =
                    OutgoingStreamContext(
                        session = session,
                        remotePeerId = remotePeerId,
                        useFlowControl = response.ackFlowControl,
                        flowTracker = flowTracker,
                        startMark = startMark,
                        progressThrottle = RelayProgressThrottle(progressEmitIntervalMs),
                        effectiveChunkSize = chunkSizeBytes.coerceIn(4_096, RELAY_CHUNK_SIZE_BYTES),
                    )
                val completedItems = streamAllItems(streamContext) ?: return@flow

                val acknowledged = waitForSessionAck(streamContext, ackDeferred)
                drainConfirmedProgress(flowTracker)
                val cancelled = sessionMutex.withLock { outgoingCancelledSessionId == session.sessionId }
                if (cancelled) {
                    emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Cancelled))
                } else {
                    check(acknowledged) { "The recipient did not confirm delivery" }
                    emit(OutgoingTransferEvent.Completed(completedItems))
                }
            } catch (ce: CancellationException) {
                withContext(NonCancellable) {
                    withTimeoutOrNull(CANCEL_TIMEOUT_MS.milliseconds) {
                        cancelAndNotify(session.sessionId, "Transfer cancelled")
                    }
                }
                throw ce
            } catch (err: Throwable) {
                withContext(NonCancellable) {
                    withTimeoutOrNull(CANCEL_TIMEOUT_MS.milliseconds) {
                        cancelAndNotify(session.sessionId, err.message ?: "Relay transfer failed")
                    }
                }
                emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Failed(err.message ?: "Relay transfer failed")))
            } finally {
                cleanupSessionState(session.sessionId)
            }
        }

    suspend fun handleResponse(
        fromPeerId: String,
        resp: WebWireResponse,
    ) {
        val waiter =
            sessionMutex.withLock {
                if (outgoingPeer != (resp.sessionId to fromPeerId)) return@withLock null
                outgoingResponseWaiter?.takeIf { it.first == resp.sessionId }?.also {
                    outgoingResponseWaiter = null
                }
            }
        waiter?.second?.complete(resp)
    }

    suspend fun handleProgressAck(
        fromPeerId: String,
        ack: WebWireProgressAck,
    ) {
        sessionMutex.withLock {
            if (outgoingPeer != (ack.sessionId to fromPeerId)) return@withLock
            val tracker = outgoingFlowTracker?.takeIf { it.sessionId == ack.sessionId } ?: return@withLock
            val targetSize = tracker.itemSizes[ack.itemId] ?: return@withLock
            val prev = tracker.confirmedByItem[ack.itemId] ?: 0L
            val clamped = ack.bytesReceived
            val sent = tracker.sentByItem[ack.itemId] ?: return@withLock
            if (clamped !in prev..min(sent, targetSize)) return@withLock
            val delta = clamped - prev
            if (delta > 0L) {
                tracker.confirmedByItem[ack.itemId] = clamped
                tracker.totalConfirmedBytes += delta
            }
            tracker.lastAckMark = TimeSource.Monotonic.markNow()
            val elapsedMs = tracker.startMark.elapsedNow().inWholeMilliseconds
            val isItemComplete = targetSize > 0L && clamped >= targetSize
            val update =
                tracker.progressThrottle.maybeCreateProgress(
                    itemId = ack.itemId,
                    itemBytesTransferred = if (targetSize > 0L) clamped.coerceAtMost(targetSize) else clamped,
                    totalBytesTransferred = tracker.totalConfirmedBytes,
                    elapsedMs = elapsedMs,
                    forceEmit = isItemComplete,
                )
            if (update != null) {
                tracker.progressEvents.trySend(update)
            }
            tracker.ackSignal.trySend(Unit)
        }
    }

    suspend fun handleSessionAck(
        fromPeerId: String,
        ack: WebWireSessionAck,
    ) {
        val waiter =
            sessionMutex.withLock {
                if (!awaitingFinalAck || outgoingPeer != (ack.sessionId to fromPeerId)) return@withLock null
                outgoingFlowTracker?.takeIf { it.sessionId == ack.sessionId }?.ackSignal?.trySend(Unit)
                outgoingAckWaiter?.takeIf { it.first == ack.sessionId }?.also {
                    outgoingAckWaiter = null
                }
            }
        waiter?.second?.complete(Unit)
    }

    suspend fun handleRemoteCancel(
        fromPeerId: String,
        cancel: WebWireCancel,
    ) {
        sessionMutex.withLock {
            if (outgoingPeer != (cancel.sessionId to fromPeerId)) return@withLock
            if (outgoingResponseWaiter?.first == cancel.sessionId) {
                outgoingCancelledSessionId = cancel.sessionId
                outgoingResponseWaiter?.second?.complete(
                    WebWireResponse(sessionId = cancel.sessionId, decision = "DECLINED", reason = cancel.reason),
                )
                outgoingResponseWaiter = null
            }
            if (outgoingAckWaiter?.first == cancel.sessionId) {
                outgoingCancelledSessionId = cancel.sessionId
                outgoingAckWaiter?.second?.complete(Unit)
                outgoingAckWaiter = null
            }
            if (outgoingFlowTracker?.sessionId == cancel.sessionId) {
                outgoingCancelledSessionId = cancel.sessionId
                outgoingFlowTracker?.ackSignal?.trySend(Unit)
            }
        }
    }

    fun cancelOutgoingLocked(
        sessionId: String,
        reason: String?,
    ): String? {
        val target = outgoingPeer?.takeIf { it.first == sessionId }?.second ?: return null
        if (outgoingCancelledSessionId == sessionId) return null
        outgoingCancelledSessionId = sessionId
        outgoingResponseWaiter?.takeIf { it.first == sessionId }?.second?.complete(
            WebWireResponse(sessionId = sessionId, decision = "DECLINED", reason = reason),
        )
        outgoingResponseWaiter = null
        outgoingAckWaiter?.takeIf { it.first == sessionId }?.second?.complete(Unit)
        outgoingAckWaiter = null
        outgoingFlowTracker?.takeIf { it.sessionId == sessionId }?.ackSignal?.trySend(Unit)
        return target
    }

    fun failDisconnectedLocked(
        peerId: String?,
        reason: String,
    ) {
        if (peerId == null || outgoingPeer?.second == peerId) {
            outgoingResponseWaiter?.second?.completeExceptionally(IllegalStateException(reason))
            outgoingAckWaiter?.second?.completeExceptionally(IllegalStateException(reason))
            outgoingFlowTracker?.ackSignal?.close(IllegalStateException(reason))
        }
    }

    private suspend fun cancelAndNotify(
        sessionId: String,
        reason: String?,
    ) {
        val targetPeerId = sessionMutex.withLock { cancelOutgoingLocked(sessionId, reason) } ?: return
        val ignoredCancelResult =
            runCatching {
                transport.sendControl(
                    targetPeerId,
                    json.encodeToJsonElement(WebWireCancel(sessionId = sessionId, reason = reason)).jsonObject,
                )
            }
    }

    private suspend fun FlowCollector<OutgoingTransferEvent>.awaitOfferApproval(
        session: TransferSession,
        remotePeerId: String,
        verificationCode: String,
        approvalTimeoutMs: Long,
        responseDeferred: CompletableDeferred<WebWireResponse>,
    ): WebWireResponse? {
        val currentIdentity = identityProvider()
        val offer =
            WebWireOffer(
                sessionId = session.sessionId,
                verificationCode = verificationCode,
                senderName = currentIdentity.name,
                senderOs = currentIdentity.os.name,
                items = session.items.map { it.toWebWireMeta() },
                ackFlowControl = true,
            )
        transport.sendControl(remotePeerId, json.encodeToJsonElement(offer).jsonObject)

        val response = withTimeoutOrNull(approvalTimeoutMs.milliseconds) { responseDeferred.await() }
        if (response == null) {
            val ignoredTimeoutResult =
                runCatching {
                    transport.sendControl(
                        remotePeerId,
                        json
                            .encodeToJsonElement(
                                WebWireCancel(sessionId = session.sessionId, reason = "Approval timed out"),
                            ).jsonObject,
                    )
                }
            emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.TimedOut))
            return null
        }

        val wasCancelled = sessionMutex.withLock { outgoingCancelledSessionId == session.sessionId }
        if (wasCancelled) {
            emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Cancelled))
            return null
        }

        return when (response.decision) {
            "ACCEPTED" -> {
                emit(OutgoingTransferEvent.PeerAccepted)
                response
            }

            "BUSY" -> {
                emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Busy(response.reason)))
                null
            }

            else -> {
                emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Declined(response.reason)))
                null
            }
        }
    }

    private suspend fun FlowCollector<OutgoingTransferEvent>.streamAllItems(ctx: OutgoingStreamContext): List<TransferItem>? {
        val buffer = ByteArray(ctx.effectiveChunkSize)
        val completedItems = mutableListOf<TransferItem>()

        for (item in ctx.session.items) {
            if (isSessionCancelled(ctx.session.sessionId)) {
                emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Cancelled))
                return null
            }

            sendFileEvent(ctx.remotePeerId, "FILE_START", ctx.session.sessionId, item.id)

            val textBytes = item.textContent?.encodeToByteArray()
            val itemTransferred =
                if (textBytes != null && item.localUri.isNullOrBlank()) {
                    streamTextItem(ctx, item, textBytes)
                } else {
                    streamFileItem(ctx, item, buffer) ?: return null
                }

            if (item.id ==
                ctx.session.items
                    .last()
                    .id
            ) {
                sessionMutex.withLock { awaitingFinalAck = true }
            }
            sendFileEvent(ctx.remotePeerId, "FILE_END", ctx.session.sessionId, item.id)
            completedItems.add(item.copy(bytesTransferred = itemTransferred.coerceAtLeast(item.sizeBytes)))
        }
        return completedItems
    }

    private suspend fun recordSent(
        ctx: OutgoingStreamContext,
        itemId: String,
        bytes: Int,
    ) {
        sessionMutex.withLock {
            val tracker = ctx.flowTracker
            tracker.sentByItem[itemId] = (tracker.sentByItem[itemId] ?: 0L) + bytes
        }
    }

    private suspend fun FlowCollector<OutgoingTransferEvent>.streamTextItem(
        ctx: OutgoingStreamContext,
        item: TransferItem,
        textBytes: ByteArray,
    ): Long {
        var offset = 0
        var itemTransferred = 0L
        while (offset < textBytes.size) {
            awaitFlowWindow(ctx)
            val len = min(ctx.effectiveChunkSize, textBytes.size - offset)
            val chunkFrame = WebRelayProtocol.encodeWebChunkFrame(item.id, textBytes, len, offset)
            recordSent(ctx, item.id, len)
            transport.sendBinary(ctx.remotePeerId, chunkFrame)
            offset += len
            itemTransferred += len.toLong()
            ctx.totalSent += len.toLong()
            emitThrottledProgress(
                ctx = ctx,
                itemId = item.id,
                itemTransferred = itemTransferred,
                forceEmit = offset >= textBytes.size,
            )
        }
        return itemTransferred
    }

    private suspend fun FlowCollector<OutgoingTransferEvent>.streamFileItem(
        ctx: OutgoingStreamContext,
        item: TransferItem,
        buffer: ByteArray,
    ): Long? {
        var itemTransferred = 0L
        val reader = storage.openOutgoingReader(item)
        try {
            while (itemTransferred < item.sizeBytes) {
                if (isSessionCancelled(ctx.session.sessionId)) {
                    emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Cancelled))
                    return null
                }
                awaitFlowWindow(ctx)
                if (isSessionCancelled(ctx.session.sessionId)) {
                    emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Cancelled))
                    return null
                }
                val toRead = min(buffer.size.toLong(), item.sizeBytes - itemTransferred).toInt()
                val read = reader.readChunk(buffer, toRead)
                check(read > 0) { "${item.fileName} changed during transfer" }
                val chunkFrame = WebRelayProtocol.encodeWebChunkFrame(item.id, buffer, read, 0)
                recordSent(ctx, item.id, read)
                transport.sendBinary(ctx.remotePeerId, chunkFrame)
                itemTransferred += read.toLong()
                ctx.totalSent += read.toLong()
                emitThrottledProgress(
                    ctx = ctx,
                    itemId = item.id,
                    itemTransferred = itemTransferred,
                    forceEmit = itemTransferred >= item.sizeBytes,
                )
            }
            check(reader.readChunk(buffer, 1) <= 0) { "${item.fileName} changed during transfer" }
        } finally {
            withContext(NonCancellable) {
                reader.close()
            }
        }
        return itemTransferred
    }

    private suspend fun FlowCollector<OutgoingTransferEvent>.emitThrottledProgress(
        ctx: OutgoingStreamContext,
        itemId: String,
        itemTransferred: Long,
        forceEmit: Boolean,
    ) {
        if (ctx.useFlowControl) {
            drainConfirmedProgress(ctx.flowTracker)
            return
        }
        val elapsedMs = ctx.startMark.elapsedNow().inWholeMilliseconds
        val update =
            ctx.progressThrottle.maybeCreateProgress(
                itemId = itemId,
                itemBytesTransferred = itemTransferred,
                totalBytesTransferred = ctx.totalSent,
                elapsedMs = elapsedMs,
                forceEmit = forceEmit,
            )
        if (update != null) {
            emit(OutgoingTransferEvent.Progress(update))
        }
    }

    private suspend fun FlowCollector<OutgoingTransferEvent>.drainConfirmedProgress(flowTracker: OutgoingFlowTracker) {
        while (true) {
            val update = flowTracker.progressEvents.tryReceive().getOrNull() ?: break
            emit(OutgoingTransferEvent.Progress(update))
        }
    }

    private suspend fun FlowCollector<OutgoingTransferEvent>.awaitFlowWindow(ctx: OutgoingStreamContext) {
        if (!ctx.useFlowControl) return
        while (true) {
            drainConfirmedProgress(ctx.flowTracker)
            val (inFlight, idleMs, cancelled) =
                sessionMutex.withLock {
                    Triple(
                        ctx.totalSent - ctx.flowTracker.totalConfirmedBytes,
                        ctx.flowTracker.lastAckMark
                            .elapsedNow()
                            .inWholeMilliseconds,
                        outgoingCancelledSessionId == ctx.session.sessionId,
                    )
                }
            if (cancelled || inFlight < flowWindowBytes) return
            val remainingMs = stallAckTimeoutMs - idleMs
            if (remainingMs <= 0L) {
                throw IllegalStateException("Transfer stalled waiting for recipient acknowledgement")
            }
            val received =
                withTimeoutOrNull(remainingMs.milliseconds) {
                    ctx.flowTracker.ackSignal.receiveCatching()
                }
            received?.exceptionOrNull()?.let { throw it }
            if (received == null) {
                val currentIdle =
                    sessionMutex.withLock {
                        ctx.flowTracker.lastAckMark
                            .elapsedNow()
                            .inWholeMilliseconds
                    }
                if (currentIdle >= stallAckTimeoutMs) {
                    throw IllegalStateException("Transfer stalled waiting for recipient acknowledgement")
                }
            }
        }
    }

    private suspend fun FlowCollector<OutgoingTransferEvent>.waitForSessionAck(
        ctx: OutgoingStreamContext,
        ackDeferred: CompletableDeferred<Unit>,
    ): Boolean {
        while (true) {
            drainConfirmedProgress(ctx.flowTracker)
            if (ackDeferred.isCompleted) {
                ackDeferred.await()
                return true
            }
            val (idleMs, cancelled) =
                sessionMutex.withLock {
                    ctx.flowTracker.lastAckMark
                        .elapsedNow()
                        .inWholeMilliseconds to
                        (outgoingCancelledSessionId == ctx.session.sessionId)
                }
            if (cancelled) return false
            val remainingMs = stallAckTimeoutMs - idleMs
            if (remainingMs <= 0L) return false
            val stepResult =
                withTimeoutOrNull(remainingMs.milliseconds) {
                    select {
                        ackDeferred.onAwait { true }
                        ctx.flowTracker.ackSignal.onReceiveCatching { result ->
                            result.exceptionOrNull()?.let { throw it }
                            false
                        }
                    }
                }
            if (stepResult == true) {
                return true
            }
            if (stepResult == null) {
                val currentIdle =
                    sessionMutex.withLock {
                        ctx.flowTracker.lastAckMark
                            .elapsedNow()
                            .inWholeMilliseconds
                    }
                if (currentIdle >= stallAckTimeoutMs) return false
            }
        }
    }

    private suspend fun sendFileEvent(
        remotePeerId: String,
        type: String,
        sessionId: String,
        itemId: String,
    ) {
        transport.sendControl(
            remotePeerId,
            json.encodeToJsonElement(WebWireFileEvent(type = type, sessionId = sessionId, itemId = itemId)).jsonObject,
        )
    }

    private suspend fun isSessionCancelled(sessionId: String): Boolean = sessionMutex.withLock { outgoingCancelledSessionId == sessionId }

    private suspend fun cleanupSessionState(sessionId: String) {
        sessionMutex.withLock {
            if (outgoingPeer?.first == sessionId) {
                outgoingPeer = null
                awaitingFinalAck = false
            }
            if (outgoingResponseWaiter?.first == sessionId) outgoingResponseWaiter = null
            if (outgoingAckWaiter?.first == sessionId) outgoingAckWaiter = null
            if (outgoingFlowTracker?.sessionId == sessionId) {
                outgoingFlowTracker?.ackSignal?.close()
                outgoingFlowTracker?.progressEvents?.close()
                outgoingFlowTracker = null
            }
        }
    }

    private class OutgoingStreamContext(
        val session: TransferSession,
        val remotePeerId: String,
        val useFlowControl: Boolean,
        val flowTracker: OutgoingFlowTracker,
        val startMark: TimeMark,
        val progressThrottle: RelayProgressThrottle,
        val effectiveChunkSize: Int,
        var totalSent: Long = 0L,
    )

    private class OutgoingFlowTracker(
        val sessionId: String,
        val startMark: TimeMark,
        val itemSizes: Map<String, Long>,
        val progressThrottle: RelayProgressThrottle,
    ) {
        val confirmedByItem = mutableMapOf<String, Long>()
        val sentByItem = mutableMapOf<String, Long>()
        var totalConfirmedBytes: Long = 0L
        var lastAckMark: TimeMark = startMark
        val ackSignal = Channel<Unit>(Channel.CONFLATED)
        val progressEvents = Channel<ChunkProgress>(Channel.UNLIMITED)
    }

    private companion object {
        const val CANCEL_TIMEOUT_MS = 1_000L
        const val DEFAULT_STALL_ACK_TIMEOUT_MS = 30_000L
    }
}
