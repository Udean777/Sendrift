package id.sendrift.com.features.transfer.presentation

import id.sendrift.com.core.sync.OfflineSyncEngine
import id.sendrift.com.features.transfer.data.SENDRIFT_DEFAULT_PORT
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.data.TransferHistoryRepository
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.data.generateVerificationCode
import id.sendrift.com.features.transfer.domain.ChunkStreamTransport
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.PeerOfferOutcome
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.TransferIntent
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

class TransferStateMachine(
    private val discoveryDriver: LocalDiscoveryDriver,
    private val transport: ChunkStreamTransport,
    private val scope: CoroutineScope,
    private val historyRepository: TransferHistoryRepository? = null,
    private val clockMs: () -> Long = { 0L },
    private val syncEngine: OfflineSyncEngine? = null,
    private val peerSessionTransport: PeerSessionTransport? = null,
    private val approvalTimeoutMs: Long = DEFAULT_APPROVAL_TIMEOUT_MS,
) {
    private val _state = MutableStateFlow<TransferState>(TransferState.Idle)
    val state: StateFlow<TransferState> = _state.asStateFlow()

    private val _discoveryStatus = MutableStateFlow<DiscoveryStatus>(DiscoveryStatus.Idle)
    val discoveryStatus: StateFlow<DiscoveryStatus> = _discoveryStatus.asStateFlow()

    private val _isManuallyPaused = MutableStateFlow(false)
    val isManuallyPaused: StateFlow<Boolean> = _isManuallyPaused.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    private var discoveryJob: Job? = null
    private var incomingEventsJob: Job? = null
    private var transferJob: Job? = null
    private var approvalTimeoutJob: Job? = null

    private var activeSession: TransferSession? = null
    private var sessionStartMs: Long = 0L
    private var outgoingSequence: Long = 0L
    private var isForeground: Boolean = false

    private val liveIncomingSessions = mutableSetOf<String>()
    private val liveOutgoingSessions = mutableSetOf<String>()

    fun dispatch(intent: TransferIntent) {
        when (intent) {
            TransferIntent.StartDiscovery -> {
                _isManuallyPaused.value = false
                startDiscovery()
            }

            TransferIntent.StopDiscovery -> {
                _isManuallyPaused.value = true
                stopDiscovery()
            }

            TransferIntent.RefreshDiscovery -> {
                _isManuallyPaused.value = false
                startDiscovery(forceRestart = true)
            }

            is TransferIntent.SetForeground -> handleForegroundChange(intent.isForeground)

            is TransferIntent.PrepareOutgoingTransfer ->
                prepareOutgoing(intent.peer, intent.items)

            is TransferIntent.ConfirmOutgoingTransfer ->
                confirmOutgoing(intent.sessionId)

            is TransferIntent.CancelOutgoingConfirmation ->
                cancelOutgoingConfirmation(intent.sessionId)

            is TransferIntent.SelectPeerAndSend ->
                startOutgoingDirect(intent.peer, intent.items)

            is TransferIntent.ReceiveIncomingRequest ->
                receiveIncomingRequest(
                    session = intent.session,
                    verificationCode = intent.verificationCode,
                    expiresAtMs = intent.expiresAtMs,
                    fromLiveServer = false,
                )

            is TransferIntent.AcceptTransfer -> acceptTransfer(intent.sessionId)
            is TransferIntent.DeclineTransfer -> declineTransfer(intent.sessionId)
            is TransferIntent.PauseTransfer -> pauseTransfer(intent.sessionId)
            is TransferIntent.ResumeTransfer -> resumeTransfer(intent.sessionId)
            is TransferIntent.CancelTransfer -> cancelTransfer(intent.sessionId)
            TransferIntent.ResetToIdle -> resetToIdle()
        }
    }

    private fun handleForegroundChange(foreground: Boolean) {
        isForeground = foreground
        if (foreground) {
            ensureIncomingServerStarted()
            if (!_isManuallyPaused.value && discoveryJob?.isActive != true) {
                startDiscovery()
            }
        } else {
            stopDiscovery()
            if (!isSessionBusy()) {
                incomingEventsJob?.cancel()
                incomingEventsJob = null
                scope.launch {
                    peerSessionTransport?.stopServer()
                }
            }
        }
    }

    private fun ensureIncomingServerStarted() {
        val server = peerSessionTransport ?: return
        if (incomingEventsJob?.isActive == true) return

        incomingEventsJob =
            scope.launch {
                launch {
                    server.observeIncomingEvents().collect { event ->
                        handleIncomingServerEvent(event)
                    }
                }
                runCatching {
                    server.startServer(SENDRIFT_DEFAULT_PORT)
                }.onFailure { err ->
                    _messages.trySend(err.message ?: "Unable to start local receive listener")
                }
            }
    }

    private fun handleIncomingServerEvent(event: IncomingServerEvent) {
        when (event) {
            is IncomingServerEvent.OfferReceived -> {
                if (isSessionBusy()) {
                    scope.launch {
                        peerSessionTransport?.respondToOffer(
                            sessionId = event.session.sessionId,
                            accept = false,
                            busy = true,
                            reason = "Recipient is busy with another transfer",
                        )
                    }
                } else {
                    receiveIncomingRequest(
                        session = event.session,
                        verificationCode = event.verificationCode,
                        expiresAtMs = event.expiresAtMs,
                        fromLiveServer = true,
                    )
                }
            }

            is IncomingServerEvent.ReceiveStarted -> {
                val session = activeSession?.takeIf { it.sessionId == event.sessionId } ?: return
                _state.value = TransferState.Transferring(session, throughputMbps = 0.0)
            }

            is IncomingServerEvent.ReceiveProgress -> {
                val session = activeSession?.takeIf { it.sessionId == event.sessionId } ?: return
                val updatedItems =
                    session.items.map { item ->
                        if (item.id == event.update.itemId) {
                            item.copy(bytesTransferred = event.update.bytesTransferred)
                        } else {
                            item
                        }
                    }
                val updatedSession = session.copy(items = updatedItems)
                activeSession = updatedSession
                _state.value = TransferState.Transferring(updatedSession, event.update.throughputMbps)
            }

            is IncomingServerEvent.ReceiveCompleted -> {
                val session = activeSession?.takeIf { it.sessionId == event.sessionId } ?: return
                approvalTimeoutJob?.cancel()
                liveIncomingSessions.remove(event.sessionId)
                val finalSession = session.copy(items = event.savedItems)
                activeSession = finalSession
                val durationMs = (clockMs() - sessionStartMs).coerceAtLeast(0L)
                scope.launch {
                    persistSessionRecords(finalSession, TransferRecordStatus.COMPLETED, durationMs)
                }
                _state.value = TransferState.Completed(finalSession, durationMs = durationMs)
            }

            is IncomingServerEvent.ReceiveFailed -> {
                val session = activeSession?.takeIf { it.sessionId == event.sessionId } ?: return
                approvalTimeoutJob?.cancel()
                liveIncomingSessions.remove(event.sessionId)
                val durationMs = (clockMs() - sessionStartMs).coerceAtLeast(0L)
                scope.launch {
                    persistSessionRecords(session, TransferRecordStatus.FAILED, durationMs)
                }
                _state.value = TransferState.Error(event.message, retryable = true)
            }

            is IncomingServerEvent.RemoteCancelled -> {
                val session = activeSession?.takeIf { it.sessionId == event.sessionId } ?: return
                approvalTimeoutJob?.cancel()
                liveIncomingSessions.remove(event.sessionId)
                val durationMs = (clockMs() - sessionStartMs).coerceAtLeast(0L)
                scope.launch {
                    persistSessionRecords(session, TransferRecordStatus.CANCELLED, durationMs)
                }
                activeSession = null
                sessionStartMs = 0L
                _state.value = TransferState.Idle
                _messages.trySend(
                    event.reason ?: "${session.peer.name} cancelled the transfer",
                )
            }
        }
    }

    private fun startDiscovery(forceRestart: Boolean = false) {
        if (!forceRestart && discoveryJob?.isActive == true) return
        discoveryJob?.cancel()

        val previousPeers =
            when (val status = _discoveryStatus.value) {
                is DiscoveryStatus.Scanning -> status.peers
                else -> emptyList()
            }
        _discoveryStatus.value = DiscoveryStatus.Scanning(previousPeers)
        if (_state.value is TransferState.Idle) {
            _state.value = TransferState.Discovering(previousPeers)
        }

        discoveryJob =
            scope.launch {
                discoveryDriver
                    .discoverPeers()
                    .catch { e ->
                        val msg = e.message ?: "Discovery failed"
                        val denied =
                            msg.contains("permission", ignoreCase = true) ||
                                msg.contains("denied", ignoreCase = true) ||
                                msg.contains("-65555")
                        _discoveryStatus.value =
                            if (denied) {
                                DiscoveryStatus.PermissionDenied(msg)
                            } else {
                                DiscoveryStatus.Error(msg, retryable = true)
                            }
                        if (_state.value is TransferState.Discovering) {
                            _state.value = TransferState.Error(msg, retryable = true)
                        }
                    }.collect { peers ->
                        _discoveryStatus.value = DiscoveryStatus.Scanning(peers)
                        if (_state.value is TransferState.Discovering || _state.value is TransferState.Idle) {
                            _state.value = TransferState.Discovering(peers)
                        }
                    }
            }
    }

    private fun stopDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        _discoveryStatus.value = DiscoveryStatus.Idle

        scope.launch { discoveryDriver.stop() }

        if (_state.value is TransferState.Discovering) {
            _state.value = TransferState.Idle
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
        sessionStartMs = 0L
        _state.value = TransferState.Idle
    }

    private fun confirmOutgoing(sessionId: String) {
        val current = _state.value as? TransferState.ConfirmingSend ?: return
        if (current.session.sessionId != sessionId) return

        val session = current.session
        val peerTransport = peerSessionTransport
        if (peerTransport == null) {
            sessionStartMs = clockMs()
            beginStreaming()
            return
        }

        val now = clockMs()
        val verificationCode = generateVerificationCode(session.sessionId)
        val expiresAtMs = if (now > 0L) now + approvalTimeoutMs else approvalTimeoutMs
        sessionStartMs = now
        liveOutgoingSessions.add(session.sessionId)
        _state.value =
            TransferState.WaitingForPeerApproval(
                session = session,
                verificationCode = verificationCode,
                expiresAtMs = expiresAtMs,
            )

        transferJob?.cancel()
        transferJob =
            scope.launch {
                var currentSession = session
                peerTransport
                    .sendOfferAndStream(
                        session = session,
                        verificationCode = verificationCode,
                        approvalTimeoutMs = approvalTimeoutMs,
                    ).catch { e ->
                        liveOutgoingSessions.remove(session.sessionId)
                        val durationMs = (clockMs() - sessionStartMs).coerceAtLeast(0L)
                        persistSessionRecords(currentSession, TransferRecordStatus.FAILED, durationMs)
                        activeSession = null
                        sessionStartMs = 0L
                        _state.value =
                            TransferState.Error(e.message ?: "Transfer failed", retryable = true)
                    }.collect { event ->
                        when (event) {
                            OutgoingTransferEvent.WaitingForApproval -> {
                                if (_state.value !is TransferState.WaitingForPeerApproval) {
                                    _state.value =
                                        TransferState.WaitingForPeerApproval(
                                            session = currentSession,
                                            verificationCode = verificationCode,
                                            expiresAtMs = expiresAtMs,
                                        )
                                }
                            }

                            OutgoingTransferEvent.PeerAccepted -> {
                                _state.value =
                                    TransferState.Transferring(currentSession, throughputMbps = 0.0)
                            }

                            is OutgoingTransferEvent.Progress -> {
                                val updatedItems =
                                    currentSession.items.map { item ->
                                        if (item.id == event.update.itemId) {
                                            item.copy(bytesTransferred = event.update.bytesTransferred)
                                        } else {
                                            item
                                        }
                                    }
                                currentSession = currentSession.copy(items = updatedItems)
                                activeSession = currentSession
                                _state.value =
                                    TransferState.Transferring(
                                        currentSession,
                                        event.update.throughputMbps,
                                    )
                            }

                            is OutgoingTransferEvent.Completed -> {
                                liveOutgoingSessions.remove(session.sessionId)
                                currentSession = currentSession.copy(items = event.items)
                                activeSession = currentSession
                                val durationMs = (clockMs() - sessionStartMs).coerceAtLeast(0L)
                                persistSessionRecords(
                                    currentSession,
                                    TransferRecordStatus.COMPLETED,
                                    durationMs,
                                )
                                _state.value =
                                    TransferState.Completed(currentSession, durationMs = durationMs)
                            }

                            is OutgoingTransferEvent.Terminated -> {
                                liveOutgoingSessions.remove(session.sessionId)
                                handleOutgoingTermination(currentSession, event.outcome)
                            }
                        }
                    }
            }
    }

    private suspend fun handleOutgoingTermination(
        session: TransferSession,
        outcome: PeerOfferOutcome,
    ) {
        val durationMs = (clockMs() - sessionStartMs).coerceAtLeast(0L)
        when (outcome) {
            PeerOfferOutcome.Accepted -> Unit
            is PeerOfferOutcome.Declined -> {
                persistSessionRecords(session, TransferRecordStatus.CANCELLED, durationMs)
                activeSession = null
                sessionStartMs = 0L
                _state.value = TransferState.Idle
                _messages.trySend(
                    outcome.reason ?: "${session.peer.name} declined the file transfer",
                )
            }

            is PeerOfferOutcome.Busy -> {
                activeSession = null
                sessionStartMs = 0L
                _state.value = TransferState.Idle
                _messages.trySend(
                    outcome.reason ?: "${session.peer.name} is busy with another transfer",
                )
            }

            PeerOfferOutcome.Cancelled -> {
                persistSessionRecords(session, TransferRecordStatus.CANCELLED, durationMs)
                activeSession = null
                sessionStartMs = 0L
                _state.value = TransferState.Idle
            }

            PeerOfferOutcome.TimedOut -> {
                persistSessionRecords(session, TransferRecordStatus.CANCELLED, durationMs)
                activeSession = null
                sessionStartMs = 0L
                _state.value = TransferState.Idle
                _messages.trySend("No response from ${session.peer.name} (request timed out)")
            }

            is PeerOfferOutcome.Failed -> {
                persistSessionRecords(session, TransferRecordStatus.FAILED, durationMs)
                _state.value = TransferState.Error(outcome.message, retryable = true)
            }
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
        val sessionSuffix = if (now > 0L) "$now-${++outgoingSequence}" else "${items.size}-${++outgoingSequence}"
        return TransferSession(
            sessionId = "tx-${peer.id}-$sessionSuffix",
            peer = peer,
            items = items,
            isIncoming = false,
        )
    }

    private fun receiveIncomingRequest(
        session: TransferSession,
        verificationCode: String,
        expiresAtMs: Long,
        fromLiveServer: Boolean,
    ) {
        if (fromLiveServer) {
            liveIncomingSessions.add(session.sessionId)
        } else {
            liveIncomingSessions.remove(session.sessionId)
        }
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
        _state.value =
            TransferState.AwaitingApproval(
                session = session,
                verificationCode = code,
                expiresAtMs = effectiveExpiresAt,
            )

        approvalTimeoutJob?.cancel()
        if (fromLiveServer) {
            approvalTimeoutJob =
                scope.launch {
                    delay(approvalTimeoutMs.milliseconds)
                    val awaiting = _state.value as? TransferState.AwaitingApproval
                    if (awaiting != null && awaiting.session.sessionId == session.sessionId) {
                        liveIncomingSessions.remove(session.sessionId)
                        peerSessionTransport?.respondToOffer(
                            sessionId = session.sessionId,
                            accept = false,
                            reason = "Timed out waiting for recipient",
                        )
                        val durationMs = (clockMs() - sessionStartMs).coerceAtLeast(0L)
                        persistSessionRecords(session, TransferRecordStatus.CANCELLED, durationMs)
                        activeSession = null
                        sessionStartMs = 0L
                        _state.value = TransferState.Idle
                        _messages.trySend("Incoming request from ${session.peer.name} timed out")
                    }
                }
        }
    }

    private fun acceptTransfer(sessionId: String) {
        val session = activeSession?.takeIf { it.sessionId == sessionId } ?: return
        approvalTimeoutJob?.cancel()
        if (sessionId in liveIncomingSessions && peerSessionTransport != null) {
            _state.value = TransferState.Transferring(session, throughputMbps = 0.0)
            scope.launch {
                peerSessionTransport.respondToOffer(sessionId = sessionId, accept = true)
            }
        } else {
            beginStreaming()
        }
    }

    private fun declineTransfer(sessionId: String) {
        val session = activeSession?.takeIf { it.sessionId == sessionId }
        approvalTimeoutJob?.cancel()
        if (sessionId in liveIncomingSessions && peerSessionTransport != null) {
            liveIncomingSessions.remove(sessionId)
            scope.launch {
                peerSessionTransport.respondToOffer(
                    sessionId = sessionId,
                    accept = false,
                    reason = "Declined by recipient",
                )
                if (session != null) {
                    val durationMs = (clockMs() - sessionStartMs).coerceAtLeast(0L)
                    persistSessionRecords(session, TransferRecordStatus.CANCELLED, durationMs)
                }
            }
            activeSession = null
            sessionStartMs = 0L
            _state.value = TransferState.Idle
        } else {
            cancelTransfer(sessionId)
        }
    }

    private fun beginStreaming() {
        val session = activeSession ?: return
        if (sessionStartMs == 0L) {
            sessionStartMs = clockMs()
        }

        transferJob?.cancel()
        _state.value = TransferState.Transferring(session, throughputMbps = 0.0)

        transferJob =
            scope.launch {
                var currentSession = session

                transport
                    .sendSession(currentSession)
                    .catch { e ->
                        val durationMs = (clockMs() - sessionStartMs).coerceAtLeast(0L)
                        persistSessionRecords(currentSession, TransferRecordStatus.FAILED, durationMs)
                        _state.value =
                            TransferState.Error(e.message ?: "Transfer failed", retryable = true)
                    }.collect { update ->
                        val updatedItems =
                            currentSession.items.map { item ->
                                if (item.id == update.itemId) item.copy(bytesTransferred = update.bytesTransferred) else item
                            }
                        currentSession = currentSession.copy(items = updatedItems)
                        activeSession = currentSession

                        _state.value = TransferState.Transferring(currentSession, update.throughputMbps)

                        if (updatedItems.all { it.bytesTransferred >= it.sizeBytes }) {
                            val durationMs = (clockMs() - sessionStartMs).coerceAtLeast(0L)
                            persistSessionRecords(currentSession, TransferRecordStatus.COMPLETED, durationMs)
                            _state.value = TransferState.Completed(currentSession, durationMs = durationMs)
                        }
                    }
            }
    }

    private fun pauseTransfer(sessionId: String) {
        val session = activeSession?.takeIf { it.sessionId == sessionId } ?: return
        transferJob?.cancel()
        scope.launch { transport.pause(sessionId) }
        _state.value = TransferState.Paused(session)
    }

    private fun resumeTransfer(sessionId: String) {
        if (activeSession?.sessionId != sessionId) return
        beginStreaming()
    }

    private fun cancelTransfer(sessionId: String) {
        val session = activeSession
        approvalTimeoutJob?.cancel()
        transferJob?.cancel()
        val isLiveIncoming = liveIncomingSessions.remove(sessionId)
        val isLiveOutgoing = liveOutgoingSessions.remove(sessionId)

        scope.launch {
            if ((isLiveIncoming || isLiveOutgoing) && peerSessionTransport != null) {
                peerSessionTransport.cancelSession(sessionId, "Cancelled by user")
            } else {
                transport.cancel(sessionId)
            }
            if (session != null && session.sessionId == sessionId) {
                val durationMs = (clockMs() - sessionStartMs).coerceAtLeast(0L)
                persistSessionRecords(session, TransferRecordStatus.CANCELLED, durationMs)
            }
        }
        activeSession = null
        sessionStartMs = 0L
        _state.value = TransferState.Idle
    }

    private fun resetToIdle() {
        if (_state.value is TransferState.Completed || _state.value is TransferState.Error) {
            activeSession = null
            sessionStartMs = 0L
            _state.value = TransferState.Idle
        }
    }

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

    private suspend fun persistSessionRecords(
        session: TransferSession,
        status: TransferRecordStatus,
        durationMs: Long,
    ) {
        if (historyRepository == null && syncEngine == null) return
        val timestamp = clockMs()
        for (item in session.items) {
            val record =
                TransferHistoryRecord(
                    id = "${session.sessionId}-${item.id}",
                    sessionId = session.sessionId,
                    peerId = session.peer.id,
                    peerName = session.peer.name,
                    peerOs = session.peer.os,
                    fileName = item.fileName,
                    mimeType = item.mimeType,
                    sizeBytes = item.sizeBytes,
                    status = status,
                    isIncoming = session.isIncoming,
                    durationMs = durationMs,
                    createdAt = timestamp,
                    itemKind = item.kind,
                    textContent = item.textContent,
                )
            if (syncEngine != null) {
                syncEngine.saveOptimistically(record)
            } else {
                historyRepository?.save(record)
            }
        }
    }

    companion object {
        const val DEFAULT_APPROVAL_TIMEOUT_MS = 45_000L
    }
}
