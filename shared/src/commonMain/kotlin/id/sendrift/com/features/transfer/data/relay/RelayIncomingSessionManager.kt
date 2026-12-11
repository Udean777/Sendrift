package id.sendrift.com.features.transfer.data.relay

import id.sendrift.com.core.time.currentTimeMillis
import id.sendrift.com.features.transfer.data.IncomingItemTarget
import id.sendrift.com.features.transfer.data.PlatformTransferStorage
import id.sendrift.com.features.transfer.data.RELAY_FLOW_ACK_INTERVAL_BYTES
import id.sendrift.com.features.transfer.data.WebRelayProtocol
import id.sendrift.com.features.transfer.data.WebWireFileEvent
import id.sendrift.com.features.transfer.data.WebWireOffer
import id.sendrift.com.features.transfer.data.WebWireProgressAck
import id.sendrift.com.features.transfer.data.WebWireResponse
import id.sendrift.com.features.transfer.data.WebWireSessionAck
import id.sendrift.com.features.transfer.data.toIncomingTransferSession
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.MAX_TEXT_PREVIEW_BYTES
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.isTextLikeFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
        val isBusy =
            sessionMutex.withLock {
                incomingSession != null || isOutgoingBusyLocked()
            }
        if (isBusy) {
            transport.sendControl(
                targetPeerId = fromPeerId,
                payload = json.encodeToJsonElement(WebWireResponse(sessionId = offer.sessionId, decision = "BUSY")).jsonObject,
            )
            return
        }

        val session = offer.toIncomingTransferSession(fromPeerId)
        val relayItems =
            session.items.associate { item ->
                item.id to IncomingRelayItemState(item = item)
            }
        sessionMutex.withLock {
            incomingSession =
                IncomingRelaySession(
                    session = session,
                    remotePeerId = fromPeerId,
                    items = relayItems,
                    startMark = TimeSource.Monotonic.markNow(),
                    progressThrottle = RelayProgressThrottle(progressEmitIntervalMs),
                )
        }
        val expiresAtMs = currentTimeMillis().let { if (it > 0L) it + OFFER_EXPIRY_MS else OFFER_EXPIRY_MS }
        incomingEventsFlow.tryEmit(
            IncomingServerEvent.OfferReceived(
                session = session,
                verificationCode = offer.verificationCode,
                expiresAtMs = expiresAtMs,
            ),
        )
    }

    suspend fun handleFileStart(event: WebWireFileEvent) {
        val itemState =
            sessionMutex.withLock {
                incomingSession
                    ?.takeIf { it.session.sessionId == event.sessionId && it.accepted }
                    ?.items
                    ?.get(event.itemId)
            } ?: return
        val isInline = itemState.item.kind == TransferItemKind.TEXT || itemState.item.kind == TransferItemKind.LINK
        if (!isInline && itemState.target == null) {
            val openedTarget = storage.openIncomingTarget(itemState.item)
            itemState.target = openedTarget
            val writeChannel = Channel<ByteArray>(capacity = INCOMING_WRITE_CHANNEL_CAPACITY)
            itemState.writeChannel = writeChannel
            itemState.writerJob =
                parentScope.launch {
                    try {
                        for (chunk in writeChannel) {
                            openedTarget.writeChunk(chunk)
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (failure: Throwable) {
                        itemState.writeFailure = failure
                        writeChannel.close(failure)
                    }
                }
        }
    }

    suspend fun handleBinaryChunk(
        fromPeerId: String,
        itemId: String,
        data: ByteArray,
    ) {
        val progressInfo =
            sessionMutex.withLock {
                val active = incomingSession ?: return@withLock null
                if (!active.accepted || active.remotePeerId != fromPeerId) return@withLock null
                val itemState = active.items[itemId] ?: return@withLock null
                Pair(active, itemState)
            } ?: return

        val (active, itemState) = progressInfo
        val writeChannel = itemState.writeChannel
        val target = itemState.target
        if (writeChannel != null) {
            itemState.writeFailure?.let { throw it }
            writeChannel.send(data)
        } else if (target != null) {
            target.writeChunk(data)
        } else {
            itemState.inlineBytes.addAll(data.toList())
        }
        itemState.bytesReceived += data.size.toLong()
        active.totalBytesReceived += data.size.toLong()

        val isItemComplete = itemState.bytesReceived >= itemState.item.sizeBytes
        if (isItemComplete || itemState.bytesReceived - itemState.lastAckedBytes >= RELAY_FLOW_ACK_INTERVAL_BYTES) {
            itemState.lastAckedBytes = itemState.bytesReceived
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

    suspend fun handleFileEnd(event: WebWireFileEvent) {
        val active =
            sessionMutex.withLock {
                incomingSession?.takeIf { it.session.sessionId == event.sessionId && it.accepted }
            } ?: return
        val itemState = active.items[event.itemId] ?: return
        itemState.completed = true

        val target = itemState.target
        if (target != null) {
            try {
                itemState.closeWriterAndAwait()
                val result = target.commit()
                itemState.savedUri = result.savedUri
                if (result.savedFileName != null) {
                    itemState.savedFileName = result.savedFileName
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (failure: Throwable) {
                abortSessionItems(active)
                sessionMutex.withLock {
                    if (incomingSession?.session?.sessionId == active.session.sessionId) {
                        incomingSession = null
                    }
                }
                incomingEventsFlow.tryEmit(
                    IncomingServerEvent.ReceiveFailed(
                        sessionId = active.session.sessionId,
                        message = failure.message ?: "Unable to save received file",
                    ),
                )
                return
            }
            if (itemState.item.textContent == null &&
                itemState.bytesReceived in 1L..MAX_TEXT_PREVIEW_BYTES &&
                isTextLikeFile(itemState.item.fileName, itemState.item.mimeType) &&
                itemState.inlineBytes.isNotEmpty()
            ) {
                itemState.textPreview = itemState.inlineBytes.toByteArray().decodeToString()
            }
        } else if (itemState.inlineBytes.isNotEmpty()) {
            itemState.textPreview = itemState.inlineBytes.toByteArray().decodeToString()
        }

        if (active.items.values.all { it.completed }) {
            completeIncomingSession(active)
        }
    }

    suspend fun respondToOffer(
        sessionId: String,
        accept: Boolean,
        busy: Boolean,
        reason: String?,
    ) {
        val active =
            sessionMutex.withLock {
                val current = incomingSession?.takeIf { it.session.sessionId == sessionId } ?: return
                if (accept) {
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
                            ackFlowControl = accept && !busy,
                        ),
                    ).jsonObject,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (accept) {
                sessionMutex.withLock { if (incomingSession === active) incomingSession = null }
                throw error
            }
        }
        if (accept) {
            incomingEventsFlow.tryEmit(IncomingServerEvent.ReceiveStarted(sessionId))
        }
    }

    suspend fun cancelIncomingLocked(sessionId: String): String? {
        val incoming = incomingSession?.takeIf { it.session.sessionId == sessionId } ?: return null
        incomingSession = null
        abortSessionItems(incoming)
        return incoming.remotePeerId
    }

    suspend fun handleRemoteCancel(
        sessionId: String,
        reason: String?,
    ): Boolean {
        val cancelledIncoming =
            sessionMutex.withLock {
                incomingSession?.takeIf { it.session.sessionId == sessionId }?.also {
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
        val reason = if (peerId == null) "Relay connection lost" else "The other device disconnected"
        val abandoned =
            sessionMutex.withLock {
                incomingSession
                    ?.takeIf { peerId == null || it.remotePeerId == peerId }
                    ?.also { incomingSession = null }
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
                        bytesTransferred = state.bytesReceived.coerceAtLeast(base.sizeBytes),
                        localUri = state.savedUri ?: base.localUri,
                        textContent = state.textPreview ?: base.textContent,
                    )
                }
            }
        transport.sendControl(
            targetPeerId = active.remotePeerId,
            payload = json.encodeToJsonElement(WebWireSessionAck(sessionId = active.session.sessionId)).jsonObject,
        )
        sessionMutex.withLock {
            if (incomingSession?.session?.sessionId == active.session.sessionId) {
                incomingSession = null
            }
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
            runCatching { item.target?.abort() }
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

        fun abortWriter() {
            writeChannel?.close()
            writerJob?.cancel()
            writeChannel = null
            writerJob = null
        }
    }

    private companion object {
        const val OFFER_EXPIRY_MS = 45_000L
        const val EVENT_EMIT_TIMEOUT_MS = 1_000L
        const val INCOMING_WRITE_CHANNEL_CAPACITY = 16
    }
}
