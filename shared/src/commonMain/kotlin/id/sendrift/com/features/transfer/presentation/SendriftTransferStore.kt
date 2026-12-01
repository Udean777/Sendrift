package id.sendrift.com.features.transfer.presentation

import id.sendrift.com.core.sync.OfflineSyncEngine
import id.sendrift.com.core.sync.PendingSyncQueue
import id.sendrift.com.core.sync.SyncResult
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.data.TransferHistoryRepository
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferIntent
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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class SendriftTransferStore(
    private val stateMachine: TransferStateMachine,
    private val historyRepository: TransferHistoryRepository,
    pendingSyncQueue: PendingSyncQueue,
    private val offlineSyncEngine: OfflineSyncEngine,
    parentScope: CoroutineScope,
) {
    private val storeScope =
        CoroutineScope(
            parentScope.coroutineContext + SupervisorJob(parentScope.coroutineContext[Job]),
        )

    private val searchQuery = MutableStateFlow("")
    private val statusFilter = MutableStateFlow<TransferRecordStatus?>(null)
    private val syncState = MutableStateFlow<SyncUiState>(SyncUiState.Idle)
    private val cachedPeers = MutableStateFlow<List<PeerDevice>>(emptyList())

    private val _events = Channel<SendriftUiEvent>(Channel.BUFFERED)
    val events: Flow<SendriftUiEvent> = _events.receiveAsFlow()

    init {
        storeScope.launch {
            stateMachine.messages.collect { text ->
                _events.trySend(SendriftUiEvent.Message(text))
            }
        }
    }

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
            stateMachine.isManuallyPaused,
        ) { state, discovery, paused ->
            if (discovery is DiscoveryStatus.Scanning) {
                cachedPeers.value = discovery.peers
            } else if (state is TransferState.Discovering) {
                cachedPeers.value = state.peers
            }
            DiscoverySnapshot(
                transferState = state,
                discoveryStatus = discovery,
                peers = cachedPeers.value,
                isPaused = paused,
            )
        }

    val uiState: StateFlow<SendriftUiState> =
        combine(
            transferSnapshotFlow,
            historyInputsFlow,
            pendingSyncQueue.observePendingCount(),
            syncState,
        ) { snapshot, history, pendingCount, currentSyncState ->
            SendriftUiState(
                transferState = snapshot.transferState,
                discoveryStatus = snapshot.discoveryStatus,
                discoveredPeers = snapshot.peers,
                isDiscovering =
                    snapshot.discoveryStatus is DiscoveryStatus.Scanning ||
                        snapshot.transferState is TransferState.Discovering,
                isAutoDiscoveryPaused = snapshot.isPaused,
                historyRecords = history.records,
                searchQuery = history.query,
                selectedStatusFilter = history.status,
                pendingSyncCount = pendingCount,
                syncState = currentSyncState,
            )
        }.stateIn(
            scope = storeScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
            initialValue = SendriftUiState(),
        )

    fun dispatch(action: SendriftAction) {
        when (action) {
            SendriftAction.OnForeground -> stateMachine.dispatch(TransferIntent.SetForeground(true))
            SendriftAction.OnBackground -> stateMachine.dispatch(TransferIntent.SetForeground(false))
            SendriftAction.StartDiscovery -> stateMachine.dispatch(TransferIntent.StartDiscovery)
            SendriftAction.StopDiscovery -> stateMachine.dispatch(TransferIntent.StopDiscovery)
            SendriftAction.RefreshDiscovery -> stateMachine.dispatch(TransferIntent.RefreshDiscovery)

            is SendriftAction.PrepareSendFiles ->
                stateMachine.dispatch(TransferIntent.PrepareOutgoingTransfer(action.peer, action.items))

            is SendriftAction.ConfirmSend ->
                stateMachine.dispatch(TransferIntent.ConfirmOutgoingTransfer(action.sessionId))

            is SendriftAction.CancelSendConfirmation ->
                stateMachine.dispatch(TransferIntent.CancelOutgoingConfirmation(action.sessionId))

            is SendriftAction.SendFiles ->
                stateMachine.dispatch(TransferIntent.SelectPeerAndSend(action.peer, action.items))

            is SendriftAction.ReceiveIncomingRequest ->
                stateMachine.dispatch(
                    TransferIntent.ReceiveIncomingRequest(
                        session = action.session,
                        verificationCode = action.verificationCode,
                        expiresAtMs = action.expiresAtMs,
                    ),
                )

            is SendriftAction.AcceptTransfer ->
                stateMachine.dispatch(TransferIntent.AcceptTransfer(action.sessionId))

            is SendriftAction.DeclineTransfer ->
                stateMachine.dispatch(TransferIntent.DeclineTransfer(action.sessionId))

            is SendriftAction.PauseTransfer ->
                stateMachine.dispatch(TransferIntent.PauseTransfer(action.sessionId))

            is SendriftAction.ResumeTransfer ->
                stateMachine.dispatch(TransferIntent.ResumeTransfer(action.sessionId))

            is SendriftAction.CancelTransfer ->
                stateMachine.dispatch(TransferIntent.CancelTransfer(action.sessionId))

            SendriftAction.DismissCompletedOrError ->
                stateMachine.dispatch(TransferIntent.ResetToIdle)

            is SendriftAction.UpdateSearchQuery -> searchQuery.value = action.query
            is SendriftAction.SelectStatusFilter -> statusFilter.value = action.status
            is SendriftAction.DeleteHistoryRecord -> deleteRecord(action.recordId)
            SendriftAction.SyncNow -> triggerSync()
        }
    }

    fun clear() {
        storeScope.cancel()
        _events.close()
    }

    private fun deleteRecord(recordId: String) {
        storeScope.launch {
            offlineSyncEngine.deleteOptimistically(recordId)
        }
    }

    private fun triggerSync() {
        if (syncState.value is SyncUiState.Syncing) return
        syncState.value = SyncUiState.Syncing

        storeScope.launch {
            when (val result = offlineSyncEngine.sync()) {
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
                    val message = result.error.message ?: "Sync failed"
                    syncState.value =
                        SyncUiState.Failed(
                            message = message,
                            pendingCount = result.pendingCount,
                        )
                    _events.trySend(SendriftUiEvent.Message(message))
                }
            }
        }
    }
}
