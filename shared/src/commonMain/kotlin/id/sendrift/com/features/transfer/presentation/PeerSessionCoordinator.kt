package id.sendrift.com.features.transfer.presentation

import id.sendrift.com.features.transfer.data.SENDRIFT_DEFAULT_PORT
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.data.generateVerificationCode
import id.sendrift.com.features.transfer.domain.ChunkProgress
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.PeerOfferOutcome
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration.Companion.milliseconds

internal interface TransferSessionHost {
    val stateMutex: Mutex
    val currentState: TransferState
    val activeSession: TransferSession?
    var sessionStartMs: Long?

    fun setState(newState: TransferState)

    fun updateActiveSession(session: TransferSession?)

    fun isSessionBusy(): Boolean

    fun emitMessage(message: String)

    fun computeDurationMs(startMs: Long?): Long

    fun registerIncomingOffer(
        session: TransferSession,
        verificationCode: String,
        expiresAtMs: Long,
        fromLiveServer: Boolean,
    )
}

internal class PeerSessionCoordinator(
    private val peerSessionTransport: PeerSessionTransport?,
    private val scope: CoroutineScope,
    private val clockMs: () -> Long,
    private val approvalTimeoutMs: Long,
    private val historyRecorder: TransferHistoryRecorder,
    private val host: TransferSessionHost,
) {
    private var incomingEventsJob: Job? = null
    private var approvalTimeoutJob: Job? = null
    private val liveIncomingSessions = mutableSetOf<String>()
    private val liveOutgoingSessions = mutableSetOf<String>()

    val isAvailable: Boolean
        get() = peerSessionTransport != null

    fun ensureIncomingServerStarted() {
        val server = peerSessionTransport ?: return
        if (incomingEventsJob?.isActive == true) return

        incomingEventsJob =
            scope.launch {
                launch {
                    server.observeIncomingEvents().collect { event ->
                        handleIncomingServerEvent(event)
                    }
                }
                try {
                    server.startServer(SENDRIFT_DEFAULT_PORT)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (err: Exception) {
                    host.emitMessage(err.message ?: "Unable to start local receive listener")
                }
            }
    }

    fun stopServerIfIdle(isBusy: Boolean) {
        if (isBusy) return
        incomingEventsJob?.cancel()
        incomingEventsJob = null
        scope.launch {
            peerSessionTransport?.stopServer()
        }
    }

    fun isLiveSession(sessionId: String): Boolean = sessionId in liveIncomingSessions || sessionId in liveOutgoingSessions

    fun isLiveIncoming(sessionId: String): Boolean = sessionId in liveIncomingSessions

    fun markLiveIncoming(
        sessionId: String,
        fromLiveServer: Boolean,
    ) {
        if (fromLiveServer) {
            liveIncomingSessions.add(sessionId)
        } else {
            liveIncomingSessions.remove(sessionId)
        }
    }

    fun scheduleIncomingTimeout(session: TransferSession) {
        approvalTimeoutJob?.cancel()
        approvalTimeoutJob =
            scope.launch {
                delay(approvalTimeoutMs.milliseconds)
                val timedOutDuration =
                    host.stateMutex.withLock {
                        val awaiting = host.currentState as? TransferState.AwaitingApproval
                        if (awaiting != null && awaiting.session.sessionId == session.sessionId) {
                            liveIncomingSessions.remove(session.sessionId)
                            val durationMs = host.computeDurationMs(host.sessionStartMs)
                            host.updateActiveSession(null)
                            host.sessionStartMs = null
                            host.setState(TransferState.Idle)
                            host.emitMessage("Incoming request from ${session.peer.name} timed out")
                            durationMs
                        } else {
                            null
                        }
                    }
                if (timedOutDuration != null) {
                    peerSessionTransport?.respondToOffer(
                        sessionId = session.sessionId,
                        accept = false,
                        reason = "Timed out waiting for recipient",
                    )
                    historyRecorder.persistSessionRecords(
                        session,
                        TransferRecordStatus.CANCELLED,
                        timedOutDuration,
                    )
                }
            }
    }

    fun cancelApprovalTimeout() {
        approvalTimeoutJob?.cancel()
    }

    fun acceptLiveIncoming(session: TransferSession) {
        val transport = peerSessionTransport ?: return
        host.setState(TransferState.Transferring(session, throughputBytesPerSecond = 0L, canPause = false))
        scope.launch {
            transport.respondToOffer(sessionId = session.sessionId, accept = true)
        }
    }

    fun declineLiveIncoming(
        session: TransferSession?,
        sessionId: String,
        startMs: Long?,
    ) {
        val transport = peerSessionTransport ?: return
        liveIncomingSessions.remove(sessionId)
        scope.launch {
            transport.respondToOffer(
                sessionId = sessionId,
                accept = false,
                reason = "Declined by recipient",
            )
            if (session != null) {
                historyRecorder.persistSessionRecords(
                    session,
                    TransferRecordStatus.CANCELLED,
                    host.computeDurationMs(startMs),
                )
            }
        }
    }

    fun removeAndCancelIfLive(
        sessionId: String,
        reason: String,
    ): Boolean {
        val wasLive = liveIncomingSessions.remove(sessionId) || liveOutgoingSessions.remove(sessionId)
        if (!wasLive || peerSessionTransport == null) return false
        scope.launch {
            peerSessionTransport.cancelSession(sessionId, reason)
        }
        return true
    }

    fun clearLiveFlags(sessionId: String) {
        liveIncomingSessions.remove(sessionId)
        liveOutgoingSessions.remove(sessionId)
    }

    fun startLiveOutgoing(session: TransferSession): Job? {
        val peerTransport = peerSessionTransport ?: return null
        val now = clockMs()
        val verificationCode = generateVerificationCode(session.sessionId)
        val expiresAtMs = if (now > 0L) now + approvalTimeoutMs else approvalTimeoutMs
        host.sessionStartMs = now
        liveOutgoingSessions.add(session.sessionId)
        host.setState(
            TransferState.WaitingForPeerApproval(
                session = session,
                verificationCode = verificationCode,
                expiresAtMs = expiresAtMs,
            ),
        )

        return scope.launch {
            peerTransport
                .sendOfferAndStream(
                    session = session,
                    verificationCode = verificationCode,
                    approvalTimeoutMs = approvalTimeoutMs,
                ).catch { e ->
                    val failure =
                        host.stateMutex.withLock {
                            liveOutgoingSessions.remove(session.sessionId)
                            val currentSession =
                                host.activeSession?.takeIf { it.sessionId == session.sessionId } ?: session
                            val durationMs = host.computeDurationMs(host.sessionStartMs)
                            host.updateActiveSession(null)
                            host.sessionStartMs = null
                            host.setState(TransferState.Error(e.message ?: "Transfer failed", retryable = true))
                            currentSession to durationMs
                        }
                    historyRecorder.persistSessionRecords(
                        failure.first,
                        TransferRecordStatus.FAILED,
                        failure.second,
                    )
                }.collect { event ->
                    handleOutgoingEvent(session, verificationCode, expiresAtMs, event)
                }
        }
    }

    private suspend fun handleOutgoingEvent(
        session: TransferSession,
        verificationCode: String,
        expiresAtMs: Long,
        event: OutgoingTransferEvent,
    ) {
        when (event) {
            OutgoingTransferEvent.WaitingForApproval -> {
                host.stateMutex.withLock {
                    val currentSession =
                        host.activeSession?.takeIf { it.sessionId == session.sessionId } ?: session
                    if (host.currentState !is TransferState.WaitingForPeerApproval) {
                        host.setState(
                            TransferState.WaitingForPeerApproval(
                                session = currentSession,
                                verificationCode = verificationCode,
                                expiresAtMs = expiresAtMs,
                            ),
                        )
                    }
                }
            }

            OutgoingTransferEvent.PeerAccepted -> {
                host.stateMutex.withLock {
                    val currentSession =
                        host.activeSession?.takeIf { it.sessionId == session.sessionId } ?: session
                    host.setState(
                        TransferState.Transferring(
                            currentSession,
                            throughputBytesPerSecond = 0L,
                            canPause = false,
                        ),
                    )
                }
            }

            is OutgoingTransferEvent.Progress -> {
                host.stateMutex.withLock {
                    val baseSession =
                        host.activeSession?.takeIf { it.sessionId == session.sessionId } ?: session
                    val updatedSession = baseSession.copy(items = baseSession.items.withItemProgress(event.update))
                    host.updateActiveSession(updatedSession)
                    host.setState(
                        TransferState.Transferring(
                            updatedSession,
                            event.update.throughputBytesPerSecond,
                            canPause = false,
                        ),
                    )
                }
            }

            is OutgoingTransferEvent.Completed -> {
                val completion =
                    host.stateMutex.withLock {
                        liveOutgoingSessions.remove(session.sessionId)
                        val baseSession =
                            host.activeSession?.takeIf { it.sessionId == session.sessionId } ?: session
                        val finalSession = baseSession.copy(items = event.items)
                        host.updateActiveSession(finalSession)
                        val durationMs = host.computeDurationMs(host.sessionStartMs)
                        host.sessionStartMs = null
                        host.setState(TransferState.Completed(finalSession, durationMs = durationMs))
                        finalSession to durationMs
                    }
                historyRecorder.persistSessionRecords(
                    completion.first,
                    TransferRecordStatus.COMPLETED,
                    completion.second,
                )
            }

            is OutgoingTransferEvent.Terminated -> {
                val termination =
                    host.stateMutex.withLock {
                        liveOutgoingSessions.remove(session.sessionId)
                        val currentSession =
                            host.activeSession?.takeIf { it.sessionId == session.sessionId } ?: session
                        val durationMs = host.computeDurationMs(host.sessionStartMs)
                        applyOutgoingTerminationState(currentSession, event.outcome)
                        Triple(currentSession, event.outcome, durationMs)
                    }
                historyRecorder.persistOutgoingTermination(
                    termination.first,
                    termination.second,
                    termination.third,
                )
            }
        }
    }

    private fun applyOutgoingTerminationState(
        session: TransferSession,
        outcome: PeerOfferOutcome,
    ) {
        when (outcome) {
            PeerOfferOutcome.Accepted -> Unit
            is PeerOfferOutcome.Declined -> {
                host.updateActiveSession(null)
                host.sessionStartMs = null
                host.setState(TransferState.Idle)
                host.emitMessage(outcome.reason ?: "${session.peer.name} declined the file transfer")
            }

            is PeerOfferOutcome.Busy -> {
                host.updateActiveSession(null)
                host.sessionStartMs = null
                host.setState(TransferState.Idle)
                host.emitMessage(outcome.reason ?: "${session.peer.name} is busy with another transfer")
            }

            PeerOfferOutcome.Cancelled -> {
                host.updateActiveSession(null)
                host.sessionStartMs = null
                host.setState(TransferState.Idle)
            }

            PeerOfferOutcome.TimedOut -> {
                host.updateActiveSession(null)
                host.sessionStartMs = null
                host.setState(TransferState.Idle)
                host.emitMessage("No response from ${session.peer.name} (request timed out)")
            }

            is PeerOfferOutcome.Failed -> {
                host.sessionStartMs = null
                host.setState(TransferState.Error(outcome.message, retryable = true))
            }
        }
    }

    private suspend fun handleIncomingServerEvent(event: IncomingServerEvent) {
        when (event) {
            is IncomingServerEvent.OfferReceived -> {
                val shouldRejectBusy =
                    host.stateMutex.withLock {
                        if (host.isSessionBusy()) {
                            true
                        } else {
                            host.registerIncomingOffer(
                                session = event.session,
                                verificationCode = event.verificationCode,
                                expiresAtMs = event.expiresAtMs,
                                fromLiveServer = true,
                            )
                            false
                        }
                    }
                if (shouldRejectBusy) {
                    scope.launch {
                        peerSessionTransport?.respondToOffer(
                            sessionId = event.session.sessionId,
                            accept = false,
                            busy = true,
                            reason = "Recipient is busy with another transfer",
                        )
                    }
                }
            }

            is IncomingServerEvent.ReceiveStarted -> {
                host.stateMutex.withLock {
                    val session = host.activeSession?.takeIf { it.sessionId == event.sessionId } ?: return
                    host.setState(TransferState.Transferring(session, throughputBytesPerSecond = 0L, canPause = false))
                }
            }

            is IncomingServerEvent.ReceiveProgress -> {
                host.stateMutex.withLock {
                    val session = host.activeSession?.takeIf { it.sessionId == event.sessionId } ?: return
                    val updatedSession = session.copy(items = session.items.withItemProgress(event.update))
                    host.updateActiveSession(updatedSession)
                    host.setState(
                        TransferState.Transferring(
                            updatedSession,
                            event.update.throughputBytesPerSecond,
                            canPause = false,
                        ),
                    )
                }
            }

            is IncomingServerEvent.ReceiveCompleted -> {
                val completion =
                    host.stateMutex.withLock {
                        val session = host.activeSession?.takeIf { it.sessionId == event.sessionId } ?: return
                        approvalTimeoutJob?.cancel()
                        liveIncomingSessions.remove(event.sessionId)
                        val finalSession = session.copy(items = event.savedItems)
                        val durationMs = host.computeDurationMs(host.sessionStartMs)
                        host.updateActiveSession(finalSession)
                        host.sessionStartMs = null
                        host.setState(TransferState.Completed(finalSession, durationMs = durationMs))
                        finalSession to durationMs
                    }
                historyRecorder.persistSessionRecords(
                    completion.first,
                    TransferRecordStatus.COMPLETED,
                    completion.second,
                )
            }

            is IncomingServerEvent.ReceiveFailed -> {
                val failure =
                    host.stateMutex.withLock {
                        val session = host.activeSession?.takeIf { it.sessionId == event.sessionId } ?: return
                        approvalTimeoutJob?.cancel()
                        liveIncomingSessions.remove(event.sessionId)
                        val durationMs = host.computeDurationMs(host.sessionStartMs)
                        host.sessionStartMs = null
                        host.setState(TransferState.Error(event.message, retryable = true))
                        session to durationMs
                    }
                historyRecorder.persistSessionRecords(
                    failure.first,
                    TransferRecordStatus.FAILED,
                    failure.second,
                )
            }

            is IncomingServerEvent.RemoteCancelled -> {
                val cancelled =
                    host.stateMutex.withLock {
                        val session = host.activeSession?.takeIf { it.sessionId == event.sessionId } ?: return
                        approvalTimeoutJob?.cancel()
                        liveIncomingSessions.remove(event.sessionId)
                        val durationMs = host.computeDurationMs(host.sessionStartMs)
                        host.updateActiveSession(null)
                        host.sessionStartMs = null
                        host.setState(TransferState.Idle)
                        host.emitMessage(event.reason ?: "${session.peer.name} cancelled the transfer")
                        session to durationMs
                    }
                historyRecorder.persistSessionRecords(
                    cancelled.first,
                    TransferRecordStatus.CANCELLED,
                    cancelled.second,
                )
            }
        }
    }
}

internal fun List<TransferItem>.withItemProgress(update: ChunkProgress): List<TransferItem> =
    map { item ->
        if (item.id == update.itemId) {
            item.copy(bytesTransferred = update.bytesTransferred)
        } else {
            item
        }
    }
