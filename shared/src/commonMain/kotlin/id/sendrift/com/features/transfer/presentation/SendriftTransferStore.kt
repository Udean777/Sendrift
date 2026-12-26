package id.sendrift.com.features.transfer.presentation

import id.sendrift.com.features.transfer.application.TransferStateMachine
import id.sendrift.com.features.transfer.application.sync.OfflineSyncEngine
import id.sendrift.com.features.transfer.application.sync.PendingSyncQueue
import id.sendrift.com.features.transfer.application.sync.SyncResult
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.TransferHistoryRepository
import id.sendrift.com.features.transfer.domain.TransferIntent
import id.sendrift.com.features.transfer.domain.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.TransferState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class SendriftTransferStore(
    private val stateMachine: TransferStateMachine,
    private val historyRepository: TransferHistoryRepository,
    pendingSyncQueue: PendingSyncQueue? = null,
    private val offlineSyncEngine: OfflineSyncEngine? = null,
    parentScope: CoroutineScope,
) {
    private val storeScope =
        CoroutineScope(
            parentScope.coroutineContext + SupervisorJob(parentScope.coroutineContext[Job]),
        )

    val transferState: StateFlow<TransferState> = stateMachine.state
    val transferEndNotice = stateMachine.transferEndNotice

    fun observeRecentTransfers(): Flow<List<TransferHistoryRecord>> = historyRepository.observeAll()

    private val searchQuery = MutableStateFlow("")
    private val statusFilter = MutableStateFlow<TransferRecordStatus?>(null)
    private val syncState = MutableStateFlow<SyncUiState>(SyncUiState.Idle)

    private val syncEvents = Channel<SendriftUiEvent>(Channel.BUFFERED)
    val events: Flow<SendriftUiEvent> =
        merge(
            stateMachine.messages.map(SendriftUiEvent::Message),
            syncEvents.receiveAsFlow(),
        )

    private val historyFlow: Flow<List<TransferHistoryRecord>> =
        combine(searchQuery, statusFilter) { query, status -> query.trim() to status }
            .flatMapLatest { (trimmedQuery, status) ->
                when {
                    trimmedQuery.isNotEmpty() -> {
                        historyRepository.search(trimmedQuery).map { records ->
                            if (status == null) records else records.filter { it.status == status }
                        }
                    }

                    status != null -> historyRepository.observeByStatus(status)
                    else -> historyRepository.observeAll()
                }
            }

    private data class HistoryInputs(
        val records: List<TransferHistoryRecord>,
        val query: String,
        val status: TransferRecordStatus?,
    )

    private data class DiscoverySnapshot(
        val transferState: TransferState,
        val discoveryStatus: DiscoveryStatus,
        val peers: List<PeerDevice>,
        val isPaused: Boolean,
    )

    private val historyInputsFlow: Flow<HistoryInputs> =
        combine(
            historyFlow,
            searchQuery,
            statusFilter,
        ) { records, query, status ->
            HistoryInputs(
                records = records,
                query = query,
                status = status,
            )
        }

    private val transferSnapshotFlow: Flow<DiscoverySnapshot> =
        combine(
            stateMachine.state,
            stateMachine.discoveryStatus,
            stateMachine.cachedPeers,
            stateMachine.isManuallyPaused,
        ) { state, discovery, cachedPeers, paused ->
            val resolvedPeers =
                when {
                    discovery is DiscoveryStatus.Scanning -> discovery.peers
                    state is TransferState.Discovering -> state.peers
                    else -> cachedPeers
                }
            DiscoverySnapshot(
                transferState = state,
                discoveryStatus = discovery,
                peers = resolvedPeers,
                isPaused = paused,
            )
        }

    private val relaySnapshotFlow =
        combine(stateMachine.relayConnectionStatus, stateMachine.relayRoom, stateMachine.privateRelayEnabled, ::Triple)

    val uiState: StateFlow<SendriftUiState> =
        combine(
            transferSnapshotFlow,
            historyInputsFlow,
            pendingSyncQueue?.observePendingCount() ?: flowOf(0L),
            syncState,
            relaySnapshotFlow,
        ) { snapshot, history, pendingCount, currentSyncState, (relayStatus, relayRoom, privateRelayEnabled) ->
            SendriftUiState(
                transferState = snapshot.transferState,
                discoveryStatus = snapshot.discoveryStatus,
                discoveredPeers = snapshot.peers,
                isDiscovering =
                    snapshot.discoveryStatus is DiscoveryStatus.Scanning ||
                        snapshot.transferState is TransferState.Discovering,
                isAutoDiscoveryPaused = snapshot.isPaused,
                historyRecords = history.records,
                groupedHistoryRecords = groupHistoryRecords(history.records),
                searchQuery = history.query,
                selectedStatusFilter = history.status,
                pendingSyncCount = pendingCount,
                syncState = currentSyncState,
                relayConnectionStatus = relayStatus,
                relayRoomCode = relayRoom.displayCode,
                relayInvite = relayRoom.guestInvite,
                privateRelayEnabled = privateRelayEnabled,
                isRelayRoomChangePending = relayRoom.pending != null,
                relayInviteExpiresAtMs = relayRoom.inviteExpiresAtMs,
            )
        }.stateIn(
            scope = storeScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
            initialValue =
                SendriftUiState(
                    relayConnectionStatus = stateMachine.relayConnectionStatus.value,
                    relayRoomCode = stateMachine.relayRoom.value.displayCode,
                    relayInvite = stateMachine.relayRoom.value.guestInvite,
                    relayInviteExpiresAtMs = stateMachine.relayRoom.value.inviteExpiresAtMs,
                    privateRelayEnabled = stateMachine.privateRelayEnabled.value,
                ),
        )

    suspend fun awaitTransferCleanup() = stateMachine.awaitTransferCleanup()

    fun dispatch(action: SendriftAction) {
        val intent = action.toTransferIntentOrNull()
        if (intent != null) {
            stateMachine.dispatch(intent)
            return
        }
        when (action) {
            is SendriftAction.UpdateSearchQuery -> searchQuery.value = action.query
            is SendriftAction.SelectStatusFilter -> statusFilter.value = action.status
            is SendriftAction.DeleteHistoryRecord -> deleteRecord(action.recordId)
            SendriftAction.ClearAllHistory -> clearAllHistory()
            SendriftAction.SyncNow -> triggerSync()
            else -> Unit
        }
    }

    fun clear() {
        storeScope.cancel()
        syncEvents.close()
    }

    private fun deleteRecord(recordId: String) {
        storeScope.launch {
            val engine = offlineSyncEngine
            if (engine != null) {
                engine.deleteOptimistically(recordId)
            } else {
                historyRepository.deleteById(recordId)
            }
        }
    }

    private fun clearAllHistory() {
        storeScope.launch {
            val engine = offlineSyncEngine
            if (engine == null) {
                historyRepository.clearAll()
            } else {
                historyRepository.observeAll().first().forEach { record ->
                    engine.deleteOptimistically(record.id)
                }
            }
        }
    }

    private fun triggerSync() {
        val engine = offlineSyncEngine ?: return
        if (syncState.value is SyncUiState.Syncing) return
        syncState.value = SyncUiState.Syncing

        storeScope.launch {
            when (val result = engine.sync()) {
                is SyncResult.Success -> {
                    syncState.value =
                        SyncUiState.Synced(
                            pushedCount = result.pushedCount,
                            pulledCount = result.pulledCount,
                            resolvedConflicts = result.resolvedConflicts,
                            timestampMs = result.serverTimestampMs,
                        )
                }

                is SyncResult.Failed -> {
                    val message = UserFacingErrorMapper.syncError(result.error)
                    syncState.value =
                        SyncUiState.Failed(
                            message = message,
                            pendingCount = result.pendingCount,
                        )
                    syncEvents.trySend(SendriftUiEvent.Message(message))
                }
            }
        }
    }
}

private fun SendriftAction.toTransferIntentOrNull(): TransferIntent? =
    when (this) {
        SendriftAction.OnForeground -> TransferIntent.SetForeground(true)
        SendriftAction.OnBackground -> TransferIntent.SetForeground(false)
        SendriftAction.StartDiscovery -> TransferIntent.StartDiscovery
        SendriftAction.StopDiscovery -> TransferIntent.StopDiscovery
        SendriftAction.RefreshDiscovery -> TransferIntent.RefreshDiscovery
        is SendriftAction.UpdateDeviceName -> TransferIntent.UpdateDeviceName(name)
        is SendriftAction.SetRelayRoom -> TransferIntent.SetRelayRoom(code)
        SendriftAction.CreateRelayInvite -> TransferIntent.CreateRelayInvite
        is SendriftAction.PrepareSendFiles -> TransferIntent.PrepareOutgoingTransfer(peer, items)
        is SendriftAction.RetrySend -> TransferIntent.RetryOutgoingTransfer(sessionId, peer)
        is SendriftAction.ConfirmSend -> TransferIntent.ConfirmOutgoingTransfer(sessionId)
        is SendriftAction.CancelSendConfirmation -> TransferIntent.CancelOutgoingConfirmation(sessionId)
        is SendriftAction.SendFiles -> TransferIntent.SelectPeerAndSend(peer, items)
        is SendriftAction.ReceiveIncomingRequest ->
            TransferIntent.ReceiveIncomingRequest(
                session = session,
                verificationCode = verificationCode,
                expiresAtMs = expiresAtMs,
            )

        is SendriftAction.AcceptTransfer -> TransferIntent.AcceptTransfer(sessionId)
        is SendriftAction.DeclineTransfer -> TransferIntent.DeclineTransfer(sessionId)
        is SendriftAction.PauseTransfer -> TransferIntent.PauseTransfer(sessionId)
        is SendriftAction.ResumeTransfer -> TransferIntent.ResumeTransfer(sessionId)
        is SendriftAction.CancelTransfer -> TransferIntent.CancelTransfer(sessionId)
        is SendriftAction.InterruptTransfer -> TransferIntent.InterruptTransfer(sessionId, reason)
        SendriftAction.DismissCompletedOrError -> TransferIntent.ResetToIdle
        is SendriftAction.UpdateSearchQuery,
        is SendriftAction.SelectStatusFilter,
        is SendriftAction.DeleteHistoryRecord,
        SendriftAction.ClearAllHistory,
        SendriftAction.SyncNow,
        -> null
    }
