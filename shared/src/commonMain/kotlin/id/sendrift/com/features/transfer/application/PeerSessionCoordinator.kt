package id.sendrift.com.features.transfer.application

import id.sendrift.com.features.transfer.domain.ChunkProgress
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.PeerOfferOutcome
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.SENDRIFT_DEFAULT_PORT
import id.sendrift.com.features.transfer.domain.TransferEndKind
import id.sendrift.com.features.transfer.domain.TransferEndNotice
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.domain.generateVerificationCode
import id.sendrift.com.features.transfer.presentation.UserFacingErrorMapper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlin.time.Duration.Companion.milliseconds

internal interface TransferSessionHost {
    val stateMutex: Mutex
    val currentState: TransferState
    val activeSession: TransferSession?
    var sessionStartMs: Long?

    fun setState(newState: TransferState)

    fun finishWithNotice(notice: TransferEndNotice)

    fun updateActiveSession(session: TransferSession?)

    fun isSessionBusy(): Boolean

    fun onTransportSettled()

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
    private var serverStopJob: Job? = null
    private val pendingTransportWork = MutableStateFlow(0)

    val hasPendingTransportWork: Boolean get() = pendingTransportWork.value != 0

    suspend fun awaitTransferCleanup() {
        pendingTransportWork.first { it == 0 }
    }

    private val liveIncomingSessions = mutableSetOf<String>()
    private val liveOutgoingSessions = mutableSetOf<String>()

    val isAvailable: Boolean
        get() = peerSessionTransport != null

    fun ensureIncomingServerStarted() {
        val server = peerSessionTransport ?: return
        if (incomingEventsJob?.isActive == true) return

        incomingEventsJob =
            scope.launch {
                serverStopJob?.join()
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
                    host.emitMessage(UserFacingErrorMapper.receiveSetupError(err))
                }
            }
    }

    fun stopServer() {
        val incomingJob = incomingEventsJob
        incomingEventsJob = null
        incomingJob?.cancel()
        val previousStop = serverStopJob
        serverStopJob =
            scope.launch {
                previousStop?.join()
                incomingJob?.join()
                peerSessionTransport?.stopServer()
            }
    }

    suspend fun awaitServerStop() {
        serverStopJob?.join()
    }

    private fun sendTerminalResponse(send: suspend () -> Unit) {
        pendingTransportWork.update { it + 1 }
        scope.launch {
            try {
                withTimeoutOrNull(2_000L.milliseconds) { send() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                host.emitMessage(UserFacingErrorMapper.notifyPeerError())
            } finally {
                transportWorkFinished()
            }
        }
    }

    private suspend fun transportWorkFinished() {
        withContext(NonCancellable) {
            host.stateMutex.withLock {
                pendingTransportWork.update { (it - 1).coerceAtLeast(0) }
                host.onTransportSettled()
            }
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

    fun scheduleIncomingTimeout(
        session: TransferSession,
        expiresAtMs: Long,
    ) {
        approvalTimeoutJob?.cancel()
        approvalTimeoutJob =
            scope.launch {
                val remaining = if (expiresAtMs > 0L) expiresAtMs - clockMs() else approvalTimeoutMs
                delay(remaining.coerceIn(0L, approvalTimeoutMs).milliseconds)
                val timedOutDuration =
                    host.stateMutex.withLock {
                        val awaiting = host.currentState as? TransferState.AwaitingApproval
                        if (awaiting != null && awaiting.session.sessionId == session.sessionId) {
                            liveIncomingSessions.remove(session.sessionId)
                            val durationMs = host.computeDurationMs(host.sessionStartMs)
                            host.updateActiveSession(null)
                            host.sessionStartMs = null
                            sendTerminalResponse {
                                peerSessionTransport?.respondToOffer(
                                    sessionId = session.sessionId,
                                    accept = false,
                                    reason = "Timed out waiting for recipient",
                                )
                            }
                            val message = "The request from ${session.peer.name} expired."
                            host.finishWithNotice(TransferEndNotice(TransferEndKind.EXPIRED, message))
                            host.emitMessage(message)
                            durationMs
                        } else {
                            null
                        }
                    }
                if (timedOutDuration != null) {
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
            try {
                transport.respondToOffer(sessionId = session.sessionId, accept = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                handleIncomingServerEvent(
                    IncomingServerEvent.ReceiveFailed(session.sessionId, UserFacingErrorMapper.acceptTransferError()),
                )
            }
        }
    }

    fun declineLiveIncoming(
        session: TransferSession?,
        sessionId: String,
        startMs: Long?,
    ) {
        val transport = peerSessionTransport ?: return
        liveIncomingSessions.remove(sessionId)
        sendTerminalResponse {
            transport.respondToOffer(sessionId = sessionId, accept = false, reason = "Declined by recipient")
        }
        scope.launch {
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
        sending: Job?,
    ): Boolean {
        val wasLive = liveIncomingSessions.remove(sessionId) || liveOutgoingSessions.remove(sessionId)
        if (!wasLive || peerSessionTransport == null) return false
        sendTerminalResponse {
            peerSessionTransport.cancelSession(sessionId, reason)
            sending?.join()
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

        pendingTransportWork.update { it + 1 }
        return scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                yield()
                runOutgoing(peerTransport, session, verificationCode, expiresAtMs, now)
            } finally {
                transportWorkFinished()
            }
        }
    }

    private suspend fun runOutgoing(
        peerTransport: PeerSessionTransport,
        session: TransferSession,
        verificationCode: String,
        expiresAtMs: Long,
        startedAtMs: Long,
    ) {
        peerTransport
            .sendOfferAndStream(
                session = session,
                verificationCode = verificationCode,
                approvalTimeoutMs = approvalTimeoutMs,
            ).catch { e ->
                val failure =
                    host.stateMutex.withLock {
                        if (!liveOutgoingSessions.remove(session.sessionId)) return@catch
                        val active = host.activeSession?.takeIf { it.sessionId == session.sessionId }
                        val currentSession = active ?: session
                        val durationMs = host.computeDurationMs(startedAtMs)
                        if (active != null) {
                            host.updateActiveSession(null)
                            host.sessionStartMs = null
                            host.setState(
                                TransferState.Error(
                                    UserFacingErrorMapper.transferError(rawReason = e.message, isIncoming = false, error = e),
                                    retryable = true,
                                    session = currentSession,
                                ),
                            )
                        }
                        currentSession to durationMs
                    }
                historyRecorder.persistSessionRecords(
                    failure.first,
                    TransferRecordStatus.FAILED,
                    failure.second,
                )
            }.collect { event ->
                handleOutgoingEvent(session, verificationCode, expiresAtMs, event, startedAtMs)
            }
    }

    private suspend fun handleOutgoingEvent(
        session: TransferSession,
        verificationCode: String,
        expiresAtMs: Long,
        event: OutgoingTransferEvent,
        startedAtMs: Long,
    ) {
        when (event) {
            OutgoingTransferEvent.WaitingForApproval -> {
                host.stateMutex.withLock {
                    if (session.sessionId !in liveOutgoingSessions) return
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
                    if (session.sessionId !in liveOutgoingSessions) return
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
                    if (session.sessionId !in liveOutgoingSessions) return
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
                        if (!liveOutgoingSessions.remove(session.sessionId)) return
                        val baseSession =
                            host.activeSession?.takeIf { it.sessionId == session.sessionId } ?: session
                        val finalSession = baseSession.copy(items = event.items)
                        val durationMs =
                            if (host.activeSession?.sessionId == session.sessionId) {
                                completeActiveSession(finalSession)
                            } else {
                                host.computeDurationMs(startedAtMs)
                            }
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
                        if (!liveOutgoingSessions.remove(session.sessionId)) return
                        val currentSession =
                            host.activeSession?.takeIf { it.sessionId == session.sessionId } ?: session
                        val durationMs = host.computeDurationMs(startedAtMs)
                        if (host.activeSession?.sessionId == session.sessionId) {
                            applyOutgoingTerminationState(currentSession, event.outcome)
                        }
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

    private fun completeActiveSession(session: TransferSession): Long {
        val durationMs = host.computeDurationMs(host.sessionStartMs)
        host.updateActiveSession(session)
        host.sessionStartMs = null
        host.setState(TransferState.Completed(session, durationMs = durationMs))
        return durationMs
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
                val message = UserFacingErrorMapper.peerDeclinedMessage(session.peer.name)
                host.finishWithNotice(TransferEndNotice(TransferEndKind.DECLINED, message))
                host.emitMessage(message)
            }

            is PeerOfferOutcome.Busy -> {
                host.updateActiveSession(null)
                host.sessionStartMs = null
                host.setState(TransferState.Idle)
                host.emitMessage(UserFacingErrorMapper.peerBusyMessage(session.peer.name))
            }

            PeerOfferOutcome.Cancelled -> {
                host.updateActiveSession(null)
                host.sessionStartMs = null
                host.finishWithNotice(TransferEndNotice(TransferEndKind.CANCELLED, "The transfer was cancelled."))
            }

            PeerOfferOutcome.TimedOut -> {
                host.updateActiveSession(null)
                host.sessionStartMs = null
                val message = "${session.peer.name} didn’t respond in time. Send the request again when they’re ready."
                host.finishWithNotice(TransferEndNotice(TransferEndKind.EXPIRED, message))
                host.emitMessage(message)
            }

            is PeerOfferOutcome.Failed -> {
                host.sessionStartMs = null
                host.setState(
                    TransferState.Error(
                        UserFacingErrorMapper.transferError(rawReason = outcome.message, isIncoming = false),
                        retryable = true,
                        session = session,
                    ),
                )
            }
        }
    }

    private suspend fun handleIncomingServerEvent(event: IncomingServerEvent) {
        val terminal =
            event is IncomingServerEvent.ReceiveCompleted ||
                event is IncomingServerEvent.ReceiveFailed ||
                event is IncomingServerEvent.RemoteCancelled
        if (terminal) host.stateMutex.withLock { pendingTransportWork.value++ }
        try {
            processIncomingServerEvent(event)
        } finally {
            if (terminal) transportWorkFinished()
        }
    }

    private suspend fun processIncomingServerEvent(event: IncomingServerEvent) {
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
                        if (host.currentState is TransferState.Completed) return
                        val session = host.activeSession?.takeIf { it.sessionId == event.sessionId } ?: return
                        approvalTimeoutJob?.cancel()
                        liveIncomingSessions.remove(event.sessionId)
                        val finalSession = session.copy(items = event.savedItems)
                        finalSession to completeActiveSession(finalSession)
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
                        host.setState(
                            TransferState.Error(
                                UserFacingErrorMapper.transferError(rawReason = event.message, isIncoming = true),
                                retryable = true,
                                session = session,
                            ),
                        )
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
                        val message = UserFacingErrorMapper.remoteCancelledMessage(session.peer.name, event.reason)
                        host.finishWithNotice(TransferEndNotice(TransferEndKind.CANCELLED, message))
                        host.emitMessage(message)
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
