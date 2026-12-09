package id.sendrift.com.features.transfer.presentation

import id.sendrift.com.core.sync.OfflineSyncEngine
import id.sendrift.com.features.transfer.data.TransferHistoryRepository
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.data.generateVerificationCode
import id.sendrift.com.features.transfer.domain.ChunkStreamTransport
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.TransferIntent
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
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
) {
    private val _state = MutableStateFlow<TransferState>(TransferState.Idle)
    val state: StateFlow<TransferState> = _state.asStateFlow()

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
                _state.value = newState
            }

            override fun updateActiveSession(session: TransferSession?) {
                this@TransferStateMachine.activeSession = session
            }

            override fun isSessionBusy(): Boolean = this@TransferStateMachine.isSessionBusy()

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
    private var activeSession: TransferSession? = null
    private var sessionStartMs: Long? = null
    private var outgoingSequence: Long = 0L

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
            TransferIntent.RefreshDiscovery -> discoveryCoordinator.start(forceRestart = true)
            is TransferIntent.SetForeground -> handleForegroundChange(intent.isForeground)
            is TransferIntent.PrepareOutgoingTransfer -> prepareOutgoing(intent.peer, intent.items)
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
            TransferIntent.ResetToIdle -> resetToIdle()
        }
    }

    private fun handleForegroundChange(foreground: Boolean) {
        if (foreground) {
            peerSessionCoordinator.ensureIncomingServerStarted()
            if (!isManuallyPaused.value && !discoveryCoordinator.isScanningActive) {
                discoveryCoordinator.start(clearManualPause = false)
            }
        } else {
            discoveryCoordinator.stop(markManuallyPaused = false)
            peerSessionCoordinator.stopServerIfIdle(isSessionBusy())
        }
    }

    private fun prepareOutgoing(
        peer: PeerDevice,
        items: List<TransferItem>,
    ) {
        if (items.isEmpty() || isSessionBusy()) return
        val session = createOutgoingSession(peer, items)
        activeSession = session
        _state.value = TransferState.ConfirmingSend(session)
    }

    private fun cancelOutgoingConfirmation(sessionId: String) {
        val current = _state.value as? TransferState.ConfirmingSend ?: return
        if (current.session.sessionId != sessionId) return
        activeSession = null
        sessionStartMs = null
        _state.value = TransferState.Idle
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
        _state.value = TransferState.AwaitingApproval(session, code, effectiveExpiresAt)
        if (fromLiveServer) {
            peerSessionCoordinator.scheduleIncomingTimeout(session)
        } else {
            peerSessionCoordinator.cancelApprovalTimeout()
        }
    }

    private fun acceptTransfer(sessionId: String) {
        val session = activeSession?.takeIf { it.sessionId == sessionId } ?: return
        peerSessionCoordinator.cancelApprovalTimeout()
        if (peerSessionCoordinator.isLiveIncoming(sessionId) && peerSessionCoordinator.isAvailable) {
            peerSessionCoordinator.acceptLiveIncoming(session)
        } else {
            beginStreaming()
        }
    }

    private fun declineTransfer(sessionId: String) {
        val session = activeSession?.takeIf { it.sessionId == sessionId }
        peerSessionCoordinator.cancelApprovalTimeout()
        if (peerSessionCoordinator.isLiveIncoming(sessionId) && peerSessionCoordinator.isAvailable) {
            val startMs = sessionStartMs
            activeSession = null
            sessionStartMs = null
            _state.value = TransferState.Idle
            peerSessionCoordinator.declineLiveIncoming(session, sessionId, startMs)
        } else {
            cancelTransfer(sessionId)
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
            _messages.trySend("Pause is not supported during live peer transfers")
            return
        }
        transferJob?.cancel()
        scope.launch { transport.pause(sessionId) }
        _state.value = TransferState.Paused(session)
    }

    private fun resumeTransfer(sessionId: String) {
        if (activeSession?.sessionId != sessionId) return
        if (peerSessionCoordinator.isLiveSession(sessionId)) {
            _messages.trySend("Resume is not supported during live peer transfers")
            return
        }
        beginStreaming()
    }

    private fun cancelTransfer(sessionId: String) {
        val session = activeSession
        val startMs = sessionStartMs
        peerSessionCoordinator.cancelApprovalTimeout()
        transferJob?.cancel()
        val cancelledLive = peerSessionCoordinator.removeAndCancelIfLive(sessionId, "Cancelled by user")
        if (!cancelledLive) peerSessionCoordinator.clearLiveFlags(sessionId)
        activeSession = null
        sessionStartMs = null
        _state.value = TransferState.Idle

        scope.launch {
            if (!cancelledLive) transport.cancel(sessionId)
            if (session != null && session.sessionId == sessionId) {
                historyRecorder.persistSessionRecords(session, TransferRecordStatus.CANCELLED, computeDurationMs(startMs))
            }
        }
    }

    private fun resetToIdle() {
        if (_state.value is TransferState.Completed || _state.value is TransferState.Error) {
            activeSession = null
            sessionStartMs = null
            _state.value = TransferState.Idle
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
