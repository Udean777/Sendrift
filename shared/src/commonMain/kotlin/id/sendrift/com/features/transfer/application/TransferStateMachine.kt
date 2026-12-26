package id.sendrift.com.features.transfer.application

import id.sendrift.com.features.transfer.application.sync.OfflineSyncEngine
import id.sendrift.com.features.transfer.domain.ChunkStreamTransport
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.RelayConnectionStatus
import id.sendrift.com.features.transfer.domain.RelayDiscovery
import id.sendrift.com.features.transfer.domain.TransferEndKind
import id.sendrift.com.features.transfer.domain.TransferEndNotice
import id.sendrift.com.features.transfer.domain.TransferHistoryRepository
import id.sendrift.com.features.transfer.domain.TransferIntent
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.domain.generateVerificationCode
import id.sendrift.com.features.transfer.presentation.UserFacingErrorMapper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import id.sendrift.com.features.transfer.domain.DEFAULT_APPROVAL_TIMEOUT_MS as DOMAIN_APPROVAL_TIMEOUT_MS

class TransferStateMachine(
    discoveryDriver: LocalDiscoveryDriver,
    private val transport: ChunkStreamTransport,
    private val scope: CoroutineScope,
    historyRepository: TransferHistoryRepository? = null,
    private val clockMs: () -> Long = { 0L },
    syncEngine: OfflineSyncEngine? = null,
    peerSessionTransport: PeerSessionTransport? = null,
    private val approvalTimeoutMs: Long = DEFAULT_APPROVAL_TIMEOUT_MS,
    private val relayDiscovery: RelayDiscovery? = null,
) {
    private val _state = MutableStateFlow<TransferState>(TransferState.Idle)
    val state: StateFlow<TransferState> = _state.asStateFlow()
    private val _transferEndNotice = MutableStateFlow<TransferEndNotice?>(null)
    val transferEndNotice: StateFlow<TransferEndNotice?> = _transferEndNotice.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    private val stateMutex = Mutex()
    private val historyRecorder = TransferHistoryRecorder(historyRepository, syncEngine, clockMs)

    private val discoveryCoordinator =
        DiscoveryCoordinator(
            discoveryDriver = discoveryDriver,
            scope = scope,
            stateMutex = stateMutex,
            onDiscoveryStarted = { if (_state.value is TransferState.Idle) _state.value = TransferState.Discovering(it) },
            onPeersUpdated = {
                if (_state.value is TransferState.Discovering || _state.value is TransferState.Idle) {
                    _state.value = TransferState.Discovering(it)
                }
            },
            onDiscoveryStopped = { if (_state.value is TransferState.Discovering) _state.value = TransferState.Idle },
            onDiscoveryError = { if (_state.value is TransferState.Discovering) _state.value = TransferState.Error(it, true) },
        )

    private val sessionHost =
        object : TransferSessionHost {
            override val stateMutex: Mutex get() = this@TransferStateMachine.stateMutex
            override val currentState: TransferState get() = _state.value
            override val activeSession: TransferSession? get() = this@TransferStateMachine.activeSession
            override var sessionStartMs: Long?
                get() = this@TransferStateMachine.sessionStartMs
                set(value) {
                    this@TransferStateMachine.sessionStartMs = value
                }

            override fun setState(newState: TransferState) {
                setTransferState(newState)
            }

            override fun finishWithNotice(notice: TransferEndNotice) {
                this@TransferStateMachine.finishWithNotice(notice)
            }

            override fun updateActiveSession(session: TransferSession?) {
                this@TransferStateMachine.activeSession = session
            }

            override fun isSessionBusy(): Boolean = this@TransferStateMachine.isSessionBusy() || isInBackground

            override fun onTransportSettled() {
                reconcileTransferLifecycle()
            }

            override fun emitMessage(message: String) {
                _messages.trySend(message)
            }

            override fun computeDurationMs(startMs: Long?): Long = this@TransferStateMachine.computeDurationMs(startMs)

            override fun registerIncomingOffer(
                session: TransferSession,
                verificationCode: String,
                expiresAtMs: Long,
                fromLiveServer: Boolean,
            ) = receiveIncomingRequest(session, verificationCode, expiresAtMs, fromLiveServer)
        }

    private val peerSessionCoordinator =
        PeerSessionCoordinator(peerSessionTransport, scope, clockMs, approvalTimeoutMs, historyRecorder, sessionHost)
    private val loopbackSessionRunner = LoopbackSessionRunner(transport, scope, historyRecorder, sessionHost)

    val discoveryStatus: StateFlow<DiscoveryStatus> = discoveryCoordinator.discoveryStatus
    val isManuallyPaused: StateFlow<Boolean> = discoveryCoordinator.isManuallyPaused
    val cachedPeers: StateFlow<List<PeerDevice>> = discoveryCoordinator.cachedPeers

    private var transferJob: Job? = null
    private var isInBackground = false
    private var backgroundStopPending = false
    private var foregroundJob: Job? = null
    private var activeSession: TransferSession? = null
    private var sessionStartMs: Long? = null
    private var outgoingSequence: Long = 0L

    internal data class RelayRoom(
        val code: String? = null,
        val pending: TransferIntent.SetRelayRoom? = null,
        val guestInvite: String? = null,
        val inviteExpiresAtMs: Long? = null,
    ) {
        val displayCode: String?
            get() = code?.let { if (it.length == 6) it else "Private" }
    }

    private var relayInviteJob: Job? = null
    private val mutableRelayRoom = MutableStateFlow(RelayRoom())
    internal val relayRoom: StateFlow<RelayRoom> = mutableRelayRoom.asStateFlow()
    internal val relayConnectionStatus =
        relayDiscovery?.connectionStatus ?: MutableStateFlow(RelayConnectionStatus.UNAVAILABLE)

    internal val privateRelayEnabled = relayDiscovery?.privateRelayEnabled ?: MutableStateFlow(false)

    internal suspend fun awaitTransferCleanup() = peerSessionCoordinator.awaitTransferCleanup()

    fun dispatch(intent: TransferIntent) {
        if (stateMutex.tryLock()) {
            try {
                handleIntent(intent)
            } finally {
                stateMutex.unlock()
            }
        } else {
            scope.launch { stateMutex.withLock { handleIntent(intent) } }
        }
    }

    private fun handleIntent(intent: TransferIntent) {
        when (intent) {
            TransferIntent.StartDiscovery -> discoveryCoordinator.start()
            TransferIntent.StopDiscovery -> discoveryCoordinator.stop(markManuallyPaused = true)
            is TransferIntent.SetRelayRoom -> setRelayRoom(intent.code)
            TransferIntent.CreateRelayInvite -> createRelayInvite()
            TransferIntent.RefreshDiscovery -> discoveryCoordinator.start(forceRestart = true)
            is TransferIntent.UpdateDeviceName -> discoveryCoordinator.updateLocalDeviceName(intent.name)
            is TransferIntent.SetForeground -> handleForegroundChange(intent.isForeground)
            is TransferIntent.PrepareOutgoingTransfer -> prepareOutgoing(intent.peer, intent.items)
            is TransferIntent.RetryOutgoingTransfer -> retryOutgoing(intent.sessionId, intent.peer)
            is TransferIntent.ConfirmOutgoingTransfer -> confirmOutgoing(intent.sessionId)
            is TransferIntent.CancelOutgoingConfirmation -> cancelOutgoingConfirmation(intent.sessionId)
            is TransferIntent.SelectPeerAndSend -> startOutgoingDirect(intent.peer, intent.items)
            is TransferIntent.ReceiveIncomingRequest ->
                receiveIncomingRequest(intent.session, intent.verificationCode, intent.expiresAtMs, fromLiveServer = false)
            is TransferIntent.AcceptTransfer -> acceptTransfer(intent.sessionId)
            is TransferIntent.DeclineTransfer -> declineTransfer(intent.sessionId)
            is TransferIntent.PauseTransfer -> pauseTransfer(intent.sessionId)
            is TransferIntent.ResumeTransfer -> resumeTransfer(intent.sessionId)
            is TransferIntent.CancelTransfer -> cancelTransfer(intent.sessionId)
            is TransferIntent.InterruptTransfer -> cancelTransfer(intent.sessionId, intent.reason)
            TransferIntent.ResetToIdle -> resetToIdle()
        }
    }

    private fun setRelayRoom(rawCode: String?) {
        val discovery = relayDiscovery ?: return
        val code = rawCode?.let(discovery::normalizeRoomCode)
        if (rawCode != null && code == null) {
            _messages.trySend("Enter a private invitation link or a 6-character room code.")
            return
        }
        val room = mutableRelayRoom.value
        if (room.code == code) {
            mutableRelayRoom.value = room.copy(pending = null)
        } else if (isSessionBusy() || peerSessionCoordinator.hasPendingTransportWork) {
            mutableRelayRoom.value = room.copy(pending = TransferIntent.SetRelayRoom(code))
        } else {
            applyRelayRoom(code)
        }
    }

    private fun createRelayInvite() {
        val discovery = relayDiscovery ?: return
        if (!privateRelayEnabled.value) return
        if (isSessionBusy() || peerSessionCoordinator.hasPendingTransportWork || relayInviteJob?.isActive == true) return
        val originalRoom = mutableRelayRoom.value
        relayInviteJob =
            scope.launch {
                try {
                    val invite = discovery.createPrivateInvite() ?: return@launch
                    stateMutex.withLock {
                        if (mutableRelayRoom.value != originalRoom || isSessionBusy() || peerSessionCoordinator.hasPendingTransportWork) {
                            return@withLock
                        }
                        discovery.switchRoom(invite.hostCode)
                        mutableRelayRoom.value =
                            RelayRoom(
                                code = invite.hostCode,
                                guestInvite = invite.guestCode,
                                inviteExpiresAtMs = invite.expiresAtMs,
                            )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    _messages.trySend("Couldn’t create a private room.")
                }
            }
    }

    private fun applyRelayRoom(code: String?) {
        relayDiscovery?.switchRoom(code)
        mutableRelayRoom.value = RelayRoom(code)
    }

    private fun handleForegroundChange(foreground: Boolean) {
        isInBackground = !foreground
        foregroundJob?.cancel()
        if (foreground) {
            backgroundStopPending = false
            foregroundJob =
                scope.launch {
                    discoveryCoordinator.awaitStop()
                    peerSessionCoordinator.awaitServerStop()
                    stateMutex.withLock {
                        if (!isInBackground) {
                            peerSessionCoordinator.ensureIncomingServerStarted()
                            if (!isManuallyPaused.value && !discoveryCoordinator.isScanningActive) {
                                discoveryCoordinator.start(clearManualPause = false)
                            }
                        }
                    }
                }
        } else {
            backgroundStopPending = true
            stopDiscoveryWhenIdle()
        }
    }

    private fun setTransferState(state: TransferState) {
        if (state !is TransferState.Idle && state !is TransferState.Discovering) {
            _transferEndNotice.value = null
        }
        _state.value = state
        reconcileTransferLifecycle()
    }

    private fun reconcileTransferLifecycle() {
        if (peerSessionCoordinator.hasPendingTransportWork) return
        if (!isSessionBusy()) mutableRelayRoom.value.pending?.let { applyRelayRoom(it.code) }
        stopDiscoveryWhenIdle()
    }

    private fun stopDiscoveryWhenIdle() {
        if (!backgroundStopPending || peerSessionCoordinator.hasPendingTransportWork) return
        when (_state.value) {
            is TransferState.WaitingForPeerApproval,
            is TransferState.AwaitingApproval,
            is TransferState.Transferring,
            is TransferState.Paused,
            -> return
            else -> Unit
        }
        backgroundStopPending = false
        discoveryCoordinator.stop(markManuallyPaused = false)
        peerSessionCoordinator.stopServer()
    }

    private fun prepareOutgoing(
        peer: PeerDevice,
        items: List<TransferItem>,
    ) {
        if (items.isEmpty() || isSessionBusy()) return
        val session = createOutgoingSession(peer, items)
        activeSession = session
        setTransferState(TransferState.ConfirmingSend(session))
    }

    private fun retryOutgoing(
        sessionId: String,
        peer: PeerDevice,
    ) {
        val failure = _state.value as? TransferState.Error ?: return
        val session = failure.session ?: return
        if (!failure.retryable || session.isIncoming || session.sessionId != sessionId || session.peer.id != peer.id) return
        prepareOutgoing(peer, session.items.map { it.copy(bytesTransferred = 0L) })
    }

    private fun finishWithNotice(notice: TransferEndNotice) {
        _transferEndNotice.value = notice
        setTransferState(TransferState.Idle)
    }

    private fun cancelOutgoingConfirmation(sessionId: String) {
        val current = _state.value as? TransferState.ConfirmingSend ?: return
        if (current.session.sessionId != sessionId) return
        activeSession = null
        sessionStartMs = null
        setTransferState(TransferState.Idle)
    }

    private fun confirmOutgoing(sessionId: String) {
        val current = _state.value as? TransferState.ConfirmingSend ?: return
        if (current.session.sessionId != sessionId) return
        val liveJob = peerSessionCoordinator.startLiveOutgoing(current.session)
        if (liveJob != null) {
            transferJob?.cancel()
            transferJob = liveJob
        } else {
            sessionStartMs = clockMs()
            beginStreaming()
        }
    }

    private fun startOutgoingDirect(
        peer: PeerDevice,
        items: List<TransferItem>,
    ) {
        val session = createOutgoingSession(peer, items)
        activeSession = session
        sessionStartMs = clockMs()
        beginStreaming()
    }

    private fun createOutgoingSession(
        peer: PeerDevice,
        items: List<TransferItem>,
    ): TransferSession {
        val now = clockMs()
        val suffix = if (now > 0L) "$now-${++outgoingSequence}" else "${items.size}-${++outgoingSequence}"
        return TransferSession("tx-${peer.id}-$suffix", peer, items, isIncoming = false)
    }

    private fun receiveIncomingRequest(
        session: TransferSession,
        verificationCode: String,
        expiresAtMs: Long,
        fromLiveServer: Boolean,
    ) {
        peerSessionCoordinator.markLiveIncoming(session.sessionId, fromLiveServer)
        val code = verificationCode.ifBlank { generateVerificationCode(session.sessionId) }
        val now = clockMs()
        val effectiveExpiresAt =
            when {
                expiresAtMs > 0L -> expiresAtMs
                fromLiveServer && now > 0L -> now + approvalTimeoutMs
                else -> 0L
            }
        activeSession = session
        sessionStartMs = now
        setTransferState(TransferState.AwaitingApproval(session, code, effectiveExpiresAt))
        if (fromLiveServer) {
            peerSessionCoordinator.scheduleIncomingTimeout(session, effectiveExpiresAt)
        } else {
            peerSessionCoordinator.cancelApprovalTimeout()
        }
    }

    private fun acceptTransfer(sessionId: String) {
        val offer = _state.value as? TransferState.AwaitingApproval ?: return
        val session = offer.session.takeIf { it.sessionId == sessionId } ?: return
        if (offer.expiresAtMs > 0L && clockMs() >= offer.expiresAtMs) {
            declineTransfer(sessionId)
            _messages.trySend("This request expired. Ask the sender to send it again.")
            return
        }
        peerSessionCoordinator.cancelApprovalTimeout()
        if (peerSessionCoordinator.isLiveIncoming(sessionId) && peerSessionCoordinator.isAvailable) {
            peerSessionCoordinator.acceptLiveIncoming(session)
        } else {
            beginStreaming()
        }
    }

    private fun declineTransfer(sessionId: String) {
        val offer = _state.value as? TransferState.AwaitingApproval ?: return
        val session = offer.session.takeIf { it.sessionId == sessionId } ?: return
        peerSessionCoordinator.cancelApprovalTimeout()
        if (peerSessionCoordinator.isLiveIncoming(sessionId) && peerSessionCoordinator.isAvailable) {
            val startMs = sessionStartMs
            activeSession = null
            sessionStartMs = null
            peerSessionCoordinator.declineLiveIncoming(session, sessionId, startMs)
            finishWithNotice(TransferEndNotice(TransferEndKind.DECLINED, "You declined the transfer from ${session.peer.name}."))
        } else {
            cancelTransfer(
                sessionId,
                notice = TransferEndNotice(TransferEndKind.DECLINED, "You declined the transfer from ${session.peer.name}."),
            )
        }
    }

    private fun beginStreaming() {
        val session = activeSession ?: return
        if (sessionStartMs == null) sessionStartMs = clockMs()
        transferJob?.cancel()
        transferJob = loopbackSessionRunner.start(session)
    }

    private fun pauseTransfer(sessionId: String) {
        val session = activeSession?.takeIf { it.sessionId == sessionId } ?: return
        if (peerSessionCoordinator.isLiveSession(sessionId)) {
            _messages.trySend("You can’t pause this transfer.")
            return
        }
        transferJob?.cancel()
        scope.launch { transport.pause(sessionId) }
        setTransferState(TransferState.Paused(session))
    }

    private fun resumeTransfer(sessionId: String) {
        if (activeSession?.sessionId != sessionId) return
        if (peerSessionCoordinator.isLiveSession(sessionId)) {
            _messages.trySend("You can’t resume this transfer.")
            return
        }
        beginStreaming()
    }

    private fun cancelTransfer(
        sessionId: String,
        interruption: String? = null,
        notice: TransferEndNotice = TransferEndNotice(TransferEndKind.CANCELLED, "You cancelled the transfer."),
    ) {
        val session = activeSession?.takeIf { it.sessionId == sessionId && isSessionBusy() } ?: return
        val startMs = sessionStartMs
        peerSessionCoordinator.cancelApprovalTimeout()
        val sending = transferJob
        sending?.cancel()
        val reason = interruption ?: "Cancelled by user"
        val cancelledLive = peerSessionCoordinator.removeAndCancelIfLive(sessionId, reason, sending)
        if (!cancelledLive) peerSessionCoordinator.clearLiveFlags(sessionId)
        activeSession = null
        sessionStartMs = null
        val status = if (interruption == null) TransferRecordStatus.CANCELLED else TransferRecordStatus.FAILED
        if (interruption == null) {
            finishWithNotice(notice)
        } else {
            setTransferState(
                TransferState.Error(
                    UserFacingErrorMapper.transferError(rawReason = interruption, isIncoming = session.isIncoming),
                    retryable = true,
                    session = session,
                ),
            )
        }

        scope.launch {
            if (!cancelledLive) transport.cancel(sessionId)
            historyRecorder.persistSessionRecords(session, status, computeDurationMs(startMs))
        }
    }

    private fun resetToIdle() {
        _transferEndNotice.value = null
        if (_state.value is TransferState.Completed || _state.value is TransferState.Error) {
            activeSession = null
            sessionStartMs = null
            setTransferState(TransferState.Idle)
        }
    }

    private fun computeDurationMs(startMs: Long?): Long = startMs?.let { (clockMs() - it).coerceAtLeast(0L) } ?: 0L

    private fun isSessionBusy(): Boolean =
        when (_state.value) {
            is TransferState.ConfirmingSend,
            is TransferState.WaitingForPeerApproval,
            is TransferState.AwaitingApproval,
            is TransferState.Transferring,
            is TransferState.Paused,
            -> true

            TransferState.Idle,
            is TransferState.Discovering,
            is TransferState.Completed,
            is TransferState.Error,
            -> false
        }

    companion object {
        const val DEFAULT_APPROVAL_TIMEOUT_MS = DOMAIN_APPROVAL_TIMEOUT_MS
    }
}
