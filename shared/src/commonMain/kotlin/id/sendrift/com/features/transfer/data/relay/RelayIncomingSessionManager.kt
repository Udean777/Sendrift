package id.sendrift.com.features.transfer.data.relay

import id.sendrift.com.core.time.currentTimeMillis
import id.sendrift.com.features.transfer.data.IncomingItemTarget
import id.sendrift.com.features.transfer.data.PlatformTransferStorage
import id.sendrift.com.features.transfer.data.RELAY_FLOW_ACK_INTERVAL_BYTES
import id.sendrift.com.features.transfer.data.WebRelayProtocol
import id.sendrift.com.features.transfer.data.WebWireCancel
import id.sendrift.com.features.transfer.data.WebWireFileEvent
import id.sendrift.com.features.transfer.data.WebWireOffer
import id.sendrift.com.features.transfer.data.WebWireProgressAck
import id.sendrift.com.features.transfer.data.WebWireResponse
import id.sendrift.com.features.transfer.data.WebWireSessionAck
import id.sendrift.com.features.transfer.data.isValidWireId
import id.sendrift.com.features.transfer.data.isValidWireItem
import id.sendrift.com.features.transfer.data.toIncomingTransferSession
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal class RelayIncomingSessionManager(
    private val storage: PlatformTransferStorage,
    private val transport: RelayTransportLink,
    private val parentScope: CoroutineScope,
    private val sessionMutex: Mutex = Mutex(),
    private val progressEmitIntervalMs: Long = RelayProgressThrottle.DEFAULT_PROGRESS_EMIT_INTERVAL_MS,
    private val idleTimeoutMs: Long = DEFAULT_IDLE_TIMEOUT_MS,
) {
    private val json = WebRelayProtocol.json
    private val incomingEventsFlow = MutableSharedFlow<IncomingServerEvent>(extraBufferCapacity = 64)
    private var incomingSession: IncomingRelaySession? = null

    fun observeIncomingEvents(): Flow<IncomingServerEvent> = incomingEventsFlow.asSharedFlow()

    fun hasActiveSessionLocked(): Boolean = incomingSession != null

    suspend fun handleOffer(
        fromPeerId: String,
        offer: WebWireOffer,
        isOutgoingBusyLocked: () -> Boolean,
    ) {
        val itemIds = mutableSetOf<String>()
        var total = 0L
        val valid =
            isValidWireId(offer.sessionId) &&
                offer.senderName.length <= 256 &&
                offer.senderOs.length <= 24 &&
                offer.verificationCode.matches(Regex("[0-9]{4,6}")) &&
                offer.items.size in 1..1024 &&
                offer.items.all { item ->
                    if (!isValidWireItem(item.id, item.fileName, item.mimeType, item.sizeBytes, item.kind, item.relativePath) ||
                        !itemIds.add(item.id) ||
                        item.sizeBytes > Long.MAX_VALUE - total
                    ) {
                        return@all false
                    }
                    total += item.sizeBytes
                    true
                }
        val session = if (valid) offer.toIncomingTransferSession(fromPeerId) else null
        val registered =
            session != null &&
                sessionMutex.withLock {
                    if (incomingSession != null || isOutgoingBusyLocked()) return@withLock false
                    incomingSession =
                        IncomingRelaySession(
                            session = session,
                            remotePeerId = fromPeerId,
                            items = session.items.associate { it.id to IncomingRelayItemState(item = it) },
                            startMark = TimeSource.Monotonic.markNow(),
                            progressThrottle = RelayProgressThrottle(progressEmitIntervalMs),
                        )
                    true
                }
        if (!registered) {
            val response =
                WebWireResponse(
                    sessionId = offer.sessionId,
                    decision = if (valid) "BUSY" else "DECLINED",
                    reason = if (valid) null else "Invalid transfer offer",
                )
            transport.sendControl(fromPeerId, json.encodeToJsonElement(response).jsonObject)
            return
        }
        val expiresAtMs = currentTimeMillis().let { if (it > 0L) it + OFFER_EXPIRY_MS else OFFER_EXPIRY_MS }
        incomingEventsFlow.tryEmit(
            IncomingServerEvent.OfferReceived(
                session = checkNotNull(session),
                verificationCode = offer.verificationCode,
                expiresAtMs = expiresAtMs,
            ),
        )
    }

    suspend fun handleFileStart(
        fromPeerId: String,
        event: WebWireFileEvent,
    ) {
        val active = acceptedSession(fromPeerId, event.sessionId) ?: return
        val itemState = active.items[event.itemId]
        if (event.resumeOffset != 0L || itemState == null || itemState.started || active.items.values.any { it.started && !it.completed }) {
            failIncoming(active, "Unexpected file start")
            return
        }
        itemState.started = true
        if (itemState.item.kind.isInlineText()) return
        try {
            val openedTarget = withContext(NonCancellable) { storage.openIncomingTarget(itemState.item) }
            var registered = false
            try {
                registered =
                    sessionMutex.withLock {
                        if (incomingSession !== active) return@withLock false
                        itemState.target = openedTarget
                        val writeChannel = Channel<ByteArray>(capacity = INCOMING_WRITE_CHANNEL_CAPACITY)
                        itemState.writeChannel = writeChannel
                        itemState.writerJob =
                            parentScope.launch {
                                try {
                                    for (chunk in writeChannel) openedTarget.writeChunk(chunk)
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (failure: Exception) {
                                    writeChannel.close(failure)
                                    itemState.writeFailure = failure
                                }
                            }
                        true
                    }
            } finally {
                if (!registered) {
                    withContext(NonCancellable) { openedTarget.abort() }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (failure: Exception) {
            failIncoming(active, failure.message ?: "Unable to open received file")
        }
    }

    private suspend fun acceptedSession(
        fromPeerId: String,
        sessionId: String,
    ): IncomingRelaySession? =
        sessionMutex.withLock {
            incomingSession?.takeIf { it.session.sessionId == sessionId && it.remotePeerId == fromPeerId && it.accepted }?.also {
                it.activitySeq++
            }
        }

    suspend fun handleBinaryChunk(
        fromPeerId: String,
        itemId: String,
        data: ByteArray,
    ) {
        val active =
            sessionMutex.withLock {
                incomingSession?.takeIf { it.accepted && it.remotePeerId == fromPeerId }?.also {
                    it.activitySeq++
                }
            } ?: return
        val itemState = active.items[itemId]
        if (
            itemState == null ||
            !itemState.started ||
            itemState.completed ||
            data.isEmpty() ||
            data.size > itemState.item.sizeBytes - itemState.bytesReceived
        ) {
            failIncoming(active, "Invalid transfer chunk")
            return
        }
        try {
            val writeChannel = itemState.writeChannel
            if (writeChannel != null) {
                writeChannel.send(data)
            } else {
                itemState.inlineBytes.addAll(data.toList())
            }
        } catch (ce: CancellationException) {
            currentCoroutineContext().ensureActive()
            failIncoming(active, ce.message ?: "Unable to write received file")
            return
        } catch (failure: Exception) {
            failIncoming(active, failure.message ?: "Unable to write received file")
            return
        }
        itemState.bytesReceived += data.size.toLong()
        active.totalBytesReceived += data.size.toLong()

        val isItemComplete = itemState.bytesReceived >= itemState.item.sizeBytes
        if (isItemComplete || itemState.bytesReceived - itemState.lastAckedBytes >= RELAY_FLOW_ACK_INTERVAL_BYTES) {
            itemState.lastAckedBytes = itemState.bytesReceived
            val ignoredAckResult =
                runCatching {
                    transport.sendControl(
                        targetPeerId = active.remotePeerId,
                        payload =
                            json
                                .encodeToJsonElement(
                                    WebWireProgressAck(
                                        sessionId = active.session.sessionId,
                                        itemId = itemId,
                                        bytesReceived = itemState.bytesReceived,
                                    ),
                                ).jsonObject,
                    )
                }
        }

        val elapsedMs = active.startMark.elapsedNow().inWholeMilliseconds
        val update =
            active.progressThrottle.maybeCreateProgress(
                itemId = itemId,
                itemBytesTransferred = itemState.bytesReceived,
                totalBytesTransferred = active.totalBytesReceived,
                elapsedMs = elapsedMs,
                forceEmit = isItemComplete,
            )
        if (update != null) {
            incomingEventsFlow.tryEmit(
                IncomingServerEvent.ReceiveProgress(
                    sessionId = active.session.sessionId,
                    update = update,
                ),
            )
        }
    }

    suspend fun handleFileEnd(
        fromPeerId: String,
        event: WebWireFileEvent,
    ) {
        val active = acceptedSession(fromPeerId, event.sessionId) ?: return
        val item = active.items[event.itemId]
        if (item == null || !item.started || item.completed || item.bytesReceived != item.item.sizeBytes) {
            failIncoming(active, "Received item did not match the offer")
            return
        }

        try {
            item.closeWriterAndAwait()
            item.completed = true
            if (active.items.values.all { it.completed }) {
                sessionMutex.withLock {
                    if (incomingSession !== active) return
                    active.idleTimeoutJob?.cancel()
                    active.idleTimeoutJob = null
                    for (received in active.items.values) {
                        val result = received.target?.commit()
                        received.savedUri = result?.savedUri
                        received.savedFileName = result?.savedFileName
                        if (received.item.kind.isInlineText()) {
                            received.textPreview = received.inlineBytes.toByteArray().decodeToString()
                        }
                    }
                    incomingSession = null
                }
                completeIncomingSession(active)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (failure: Exception) {
            failIncoming(active, failure.message ?: "Unable to save received file")
        }
    }

    private suspend fun failIncoming(
        active: IncomingRelaySession,
        reason: String,
    ) {
        val currentJob = currentCoroutineContext()[Job]
        val jobToCancel =
            sessionMutex.withLock {
                if (incomingSession !== active) return
                val job = active.idleTimeoutJob
                active.idleTimeoutJob = null
                incomingSession = null
                job
            }
        if (jobToCancel != null && jobToCancel !== currentJob) {
            jobToCancel.cancel()
        }
        abortSessionItems(active)
        incomingEventsFlow.tryEmit(IncomingServerEvent.ReceiveFailed(active.session.sessionId, reason))
        try {
            val cancel = WebWireCancel(sessionId = active.session.sessionId, reason = "Transfer interrupted")
            transport.sendControl(active.remotePeerId, json.encodeToJsonElement(cancel).jsonObject)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // The receiver has already released the session.
        }
    }

    suspend fun respondToOffer(
        sessionId: String,
        accept: Boolean,
        busy: Boolean,
        reason: String?,
    ) {
        val accepted = accept && !busy
        val active =
            sessionMutex.withLock {
                val current = incomingSession?.takeIf { it.session.sessionId == sessionId && !it.accepted } ?: return
                if (accepted) {
                    current.accepted = true
                    current.startMark = TimeSource.Monotonic.markNow()
                } else {
                    incomingSession = null
                }
                current
            }
        val decision =
            when {
                busy -> "BUSY"
                accept -> "ACCEPTED"
                else -> "DECLINED"
            }
        try {
            transport.sendControl(
                active.remotePeerId,
                json
                    .encodeToJsonElement(
                        WebWireResponse(
                            sessionId = sessionId,
                            decision = decision,
                            reason = reason,
                            ackFlowControl = accepted,
                        ),
                    ).jsonObject,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (accepted) {
                sessionMutex.withLock { if (incomingSession === active) incomingSession = null }
                throw error
            }
        }
        if (accepted) {
            launchIdleWatchdog(active)
            incomingEventsFlow.tryEmit(IncomingServerEvent.ReceiveStarted(sessionId))
        }
    }

    private fun launchIdleWatchdog(active: IncomingRelaySession) {
        if (idleTimeoutMs <= 0L) return
        active.idleTimeoutJob?.cancel()
        active.idleTimeoutJob =
            parentScope.launch {
                while (true) {
                    val seqBefore =
                        sessionMutex.withLock {
                            if (incomingSession !== active || !active.accepted) return@launch
                            active.activitySeq
                        }
                    delay(idleTimeoutMs.milliseconds)
                    val timedOut =
                        sessionMutex.withLock {
                            incomingSession === active && active.accepted && active.activitySeq == seqBefore
                        }
                    if (timedOut) {
                        failIncoming(active, "File transfer timed out")
                        return@launch
                    }
                }
            }
    }

    suspend fun cancelIncomingLocked(sessionId: String): String? {
        val incoming = incomingSession?.takeIf { it.session.sessionId == sessionId } ?: return null
        incoming.idleTimeoutJob?.cancel()
        incoming.idleTimeoutJob = null
        incomingSession = null
        abortSessionItems(incoming)
        return incoming.remotePeerId
    }

    suspend fun handleRemoteCancel(
        fromPeerId: String,
        sessionId: String,
        reason: String?,
    ): Boolean {
        val cancelledIncoming =
            sessionMutex.withLock {
                incomingSession?.takeIf { it.session.sessionId == sessionId && it.remotePeerId == fromPeerId }?.also {
                    it.idleTimeoutJob?.cancel()
                    it.idleTimeoutJob = null
                    incomingSession = null
                }
            } ?: return false
        abortSessionItems(cancelledIncoming)
        incomingEventsFlow.tryEmit(
            IncomingServerEvent.RemoteCancelled(
                sessionId = sessionId,
                reason = reason,
            ),
        )
        return true
    }

    suspend fun failDisconnected(peerId: String?) {
        val reason = if (peerId == null) "Connection lost. Please try again." else "The other device disconnected"
        val abandoned =
            sessionMutex.withLock {
                incomingSession
                    ?.takeIf { peerId == null || it.remotePeerId == peerId }
                    ?.also {
                        it.idleTimeoutJob?.cancel()
                        it.idleTimeoutJob = null
                        incomingSession = null
                    }
            } ?: return

        abortSessionItems(abandoned)
        val event =
            if (abandoned.accepted) {
                IncomingServerEvent.ReceiveFailed(abandoned.session.sessionId, reason)
            } else {
                IncomingServerEvent.RemoteCancelled(abandoned.session.sessionId, reason)
            }
        withTimeoutOrNull(EVENT_EMIT_TIMEOUT_MS.milliseconds) { incomingEventsFlow.emit(event) }
    }

    private suspend fun completeIncomingSession(active: IncomingRelaySession) {
        val finalItems =
            active.session.items.map { base ->
                val state = active.items[base.id]
                if (state == null) {
                    base
                } else {
                    base.copy(
                        fileName = state.savedFileName ?: base.fileName,
                        bytesTransferred = state.bytesReceived,
                        localUri = state.savedUri ?: base.localUri,
                        textContent = state.textPreview,
                    )
                }
            }
        try {
            transport.sendControl(
                targetPeerId = active.remotePeerId,
                payload = json.encodeToJsonElement(WebWireSessionAck(sessionId = active.session.sessionId)).jsonObject,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // Delivery is already committed locally.
        }
        incomingEventsFlow.tryEmit(
            IncomingServerEvent.ReceiveCompleted(
                sessionId = active.session.sessionId,
                savedItems = finalItems,
            ),
        )
    }

    private suspend fun abortSessionItems(session: IncomingRelaySession) {
        session.items.values.forEach { item ->
            item.abortWriter()
            val ignoredAbortResult = runCatching { item.target?.abort() }
        }
    }

    private class IncomingRelaySession(
        val session: TransferSession,
        val remotePeerId: String,
        val items: Map<String, IncomingRelayItemState>,
        var startMark: TimeMark,
        val progressThrottle: RelayProgressThrottle,
        var accepted: Boolean = false,
        var totalBytesReceived: Long = 0L,
        var activitySeq: Long = 0L,
        var idleTimeoutJob: Job? = null,
    )

    private class IncomingRelayItemState(
        val item: TransferItem,
        var target: IncomingItemTarget? = null,
        var writeChannel: Channel<ByteArray>? = null,
        var writerJob: Job? = null,
        var writeFailure: Throwable? = null,
        val inlineBytes: MutableList<Byte> = mutableListOf(),
        var bytesReceived: Long = 0L,
        var lastAckedBytes: Long = 0L,
        var started: Boolean = false,
        var completed: Boolean = false,
        var savedUri: String? = null,
        var savedFileName: String? = null,
        var textPreview: String? = null,
    ) {
        suspend fun closeWriterAndAwait() {
            writeChannel?.close()
            writerJob?.join()
            writeChannel = null
            writerJob = null
            writeFailure?.let { throw it }
        }

        suspend fun abortWriter() {
            writeChannel?.cancel()
            writerJob?.cancelAndJoin()
            writeChannel = null
            writerJob = null
        }
    }

    private companion object {
        const val OFFER_EXPIRY_MS = 45_000L
        const val DEFAULT_IDLE_TIMEOUT_MS = 30_000L
        const val EVENT_EMIT_TIMEOUT_MS = 1_000L
        const val INCOMING_WRITE_CHANNEL_CAPACITY = 16
    }
}

private fun TransferItemKind.isInlineText(): Boolean = this == TransferItemKind.TEXT || this == TransferItemKind.LINK
