package id.sendrift.com.features.transfer

import id.sendrift.com.features.transfer.application.TransferStateMachine
import id.sendrift.com.features.transfer.application.sync.OfflineSyncEngine
import id.sendrift.com.features.transfer.application.sync.PendingSyncOperation
import id.sendrift.com.features.transfer.application.sync.SendriftSyncApi
import id.sendrift.com.features.transfer.application.sync.SyncHistoryRecord
import id.sendrift.com.features.transfer.application.sync.SyncPushResult
import id.sendrift.com.features.transfer.data.sync.InMemoryPendingSyncQueue
import id.sendrift.com.features.transfer.domain.ChunkProgress
import id.sendrift.com.features.transfer.domain.ChunkStreamTransport
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.RelayConnectionStatus
import id.sendrift.com.features.transfer.domain.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.TransferHistoryRepository
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.transfer.presentation.SendriftUiEvent
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import id.sendrift.com.features.transfer.presentation.SyncUiState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SendriftTransferStoreTest {
    private val peerMac =
        PeerDevice(
            id = "peer-mac",
            name = "MacBook Pro",
            os = DeviceOS.MACOS,
            host = "192.168.1.12",
            port = 53317,
            isTrusted = true,
        )

    @Test
    fun relayStatusUsesDiscoveredPeerRoutes() {
        val connected = SendriftUiState(relayConnectionStatus = RelayConnectionStatus.CONNECTED)
        val relayPeer = peerMac.copy(id = "relay-peer", isRelay = true)

        assertEquals("Connected. Waiting for devices…", connected.relayStatusText)
        assertEquals("Connected. Waiting for devices…", connected.copy(discoveredPeers = listOf(peerMac)).relayStatusText)
        assertEquals("Connected", connected.copy(discoveredPeers = listOf(relayPeer)).relayStatusText)
        assertEquals("Connected", connected.copy(discoveredPeers = listOf(peerMac, relayPeer)).relayStatusText)
    }

    private class FakeHistoryRepo : TransferHistoryRepository {
        private val records = MutableStateFlow<Map<String, TransferHistoryRecord>>(emptyMap())

        override fun observeAll(): Flow<List<TransferHistoryRecord>> = records.map { it.values.sortedByDescending { r -> r.createdAt } }

        override fun observeByStatus(status: TransferRecordStatus): Flow<List<TransferHistoryRecord>> =
            observeAll().map { list -> list.filter { it.status == status } }

        override fun search(query: String): Flow<List<TransferHistoryRecord>> =
            observeAll().map { list ->
                list.filter {
                    it.peerName.contains(query, ignoreCase = true) ||
                        it.fileName.contains(query, ignoreCase = true)
                }
            }

        override suspend fun save(record: TransferHistoryRecord) {
            records.value = records.value + (record.id to record)
        }

        override suspend fun deleteById(id: String) {
            records.value = records.value - id
        }

        override suspend fun clearAll() {
            records.value = emptyMap()
        }
    }

    private class FakeSyncApi(
        private val failure: Throwable? = null,
    ) : SendriftSyncApi {
        val pushed = mutableListOf<PendingSyncOperation>()

        override suspend fun pushOperations(operations: List<PendingSyncOperation>): SyncPushResult {
            failure?.let { throw it }
            pushed.addAll(operations)
            return SyncPushResult(
                acceptedOperationIds = operations.map { it.operationId },
                serverTimestampMs = 99_000L,
            )
        }

        override suspend fun fetchHistorySince(sinceTimestampMs: Long): List<SyncHistoryRecord> {
            failure?.let { throw it }
            return emptyList()
        }
    }

    private fun createStore(
        scope: TestScope,
        peers: List<PeerDevice> = listOf(peerMac),
        syncFailure: Throwable? = null,
    ): Triple<SendriftTransferStore, FakeHistoryRepo, FakeSyncApi> {
        var now = 10_000L
        val clock = { now.also { now += 100L } }
        val repo = FakeHistoryRepo()
        val queue = InMemoryPendingSyncQueue()
        val syncApi = FakeSyncApi(syncFailure)
        val syncEngine =
            OfflineSyncEngine(
                repository = repo,
                syncQueue = queue,
                syncApi = syncApi,
                clockMs = clock,
            )
        val discovery =
            object : LocalDiscoveryDriver {
                override fun discoverPeers(): Flow<List<PeerDevice>> = flowOf(peers)

                override suspend fun stop() = Unit
            }
        val transport =
            object : ChunkStreamTransport {
                override fun sendSession(
                    session: TransferSession,
                    chunkSizeBytes: Int,
                ): Flow<ChunkProgress> =
                    flow {
                        for (item in session.items) {
                            emit(ChunkProgress(item.id, item.sizeBytes, 55_000_000L))
                        }
                    }

                override suspend fun pause(sessionId: String) = Unit

                override suspend fun cancel(sessionId: String) = Unit
            }
        val machine =
            TransferStateMachine(
                discoveryDriver = discovery,
                transport = transport,
                scope = scope,
                historyRepository = repo,
                clockMs = clock,
                syncEngine = syncEngine,
            )
        val store =
            SendriftTransferStore(
                stateMachine = machine,
                historyRepository = repo,
                pendingSyncQueue = queue,
                offlineSyncEngine = syncEngine,
                parentScope = scope,
            )
        return Triple(store, repo, syncApi)
    }

    private fun sampleItems(count: Int): List<TransferItem> =
        List(count) { index ->
            TransferItem(
                id = "item-$index",
                fileName = "file_${index + 1}.bin",
                mimeType = "application/octet-stream",
                sizeBytes = 1_000L,
            )
        }

    @Test
    fun `discovery caches peers while file transfer completes and queues sync`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val scope = TestScope(dispatcher)
            val (store, _, syncApi) = createStore(scope)

            val collector = backgroundScope.launch(dispatcher) { store.uiState.collect {} }

            store.dispatch(SendriftAction.StartDiscovery)
            scope.advanceUntilIdle()
            assertTrue(store.uiState.value.isDiscovering)
            assertEquals(listOf(peerMac), store.uiState.value.discoveredPeers)

            store.dispatch(SendriftAction.SendFiles(peerMac, sampleItems(3)))
            scope.advanceUntilIdle()

            val state = store.uiState.value
            assertIs<TransferState.Completed>(state.transferState)
            assertEquals(listOf(peerMac), state.discoveredPeers)
            assertEquals(3, state.historyRecords.size)
            assertEquals(3L, state.pendingSyncCount)

            store.dispatch(SendriftAction.SyncNow)
            scope.advanceUntilIdle()

            val syncedState = store.uiState.value
            val syncResult = assertIs<SyncUiState.Synced>(syncedState.syncState)
            assertEquals(3, syncResult.pushedCount)
            assertEquals(0L, syncedState.pendingSyncCount)
            assertEquals(3, syncApi.pushed.size)

            store.dispatch(SendriftAction.DismissCompletedOrError)
            scope.advanceUntilIdle()
            assertIs<TransferState.Idle>(store.uiState.value.transferState)

            collector.cancel()
            store.clear()
        }

    @Test
    fun `history search and status filter and optimistic delete update state`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val scope = TestScope(dispatcher)
            val (store, repo, _) = createStore(scope)

            val collector = backgroundScope.launch(dispatcher) { store.uiState.collect {} }

            for (i in 1..30) {
                val status = TransferRecordStatus.entries[i % TransferRecordStatus.entries.size]
                repo.save(
                    TransferHistoryRecord(
                        id = "rec-$i",
                        sessionId = "tx-$i",
                        peerId = "peer-${i % 3}",
                        peerName = if (i % 2 == 0) "Pixel 8a" else "MacBook Pro",
                        peerOs = if (i % 2 == 0) DeviceOS.ANDROID else DeviceOS.MACOS,
                        fileName = "asset_$i.bin",
                        mimeType = "application/octet-stream",
                        sizeBytes = 1_048_576L,
                        status = status,
                        isIncoming = i % 2 == 0,
                        durationMs = 300L,
                        createdAt = 1_000_000L - i * 1_000L,
                    ),
                )
            }
            scope.advanceUntilIdle()

            assertEquals(30, store.uiState.value.historyRecords.size)

            store.dispatch(SendriftAction.UpdateSearchQuery("Pixel"))
            scope.advanceUntilIdle()
            assertEquals(15, store.uiState.value.historyRecords.size)
            assertTrue(
                store.uiState.value.historyRecords
                    .all { it.peerName == "Pixel 8a" },
            )

            store.dispatch(SendriftAction.SelectStatusFilter(TransferRecordStatus.COMPLETED))
            scope.advanceUntilIdle()
            assertTrue(
                store.uiState.value.historyRecords.all {
                    it.peerName == "Pixel 8a" && it.status == TransferRecordStatus.COMPLETED
                },
            )

            val targetId =
                store.uiState.value.historyRecords
                    .first()
                    .id
            store.dispatch(SendriftAction.DeleteHistoryRecord(targetId))
            scope.advanceUntilIdle()
            assertTrue(
                store.uiState.value.historyRecords
                    .none { it.id == targetId },
            )
            assertEquals(1L, store.uiState.value.pendingSyncCount)

            collector.cancel()
            store.clear()
        }

    @Test
    fun `foreground auto-discovery and prepared send confirmation work seamlessly`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val scope = TestScope(dispatcher)
            val (store, _, _) = createStore(scope)

            val collector = backgroundScope.launch(dispatcher) { store.uiState.collect {} }

            store.dispatch(SendriftAction.OnForeground)
            scope.advanceUntilIdle()
            assertTrue(store.uiState.value.isDiscovering)
            assertEquals(listOf(peerMac), store.uiState.value.discoveredPeers)

            store.dispatch(SendriftAction.PrepareSendFiles(peerMac, sampleItems(2)))
            scope.advanceUntilIdle()
            val confirming = assertIs<TransferState.ConfirmingSend>(store.uiState.value.transferState)
            assertTrue(store.uiState.value.isDiscovering)

            store.dispatch(SendriftAction.ConfirmSend(confirming.session.sessionId))
            scope.advanceUntilIdle()
            assertIs<TransferState.Completed>(store.uiState.value.transferState)
            assertTrue(store.uiState.value.isDiscovering)

            collector.cancel()
            store.clear()
        }

    @Test
    fun `sync failure surfaces failed state and ui event`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val scope = TestScope(dispatcher)
            val (store, _, _) = createStore(scope, syncFailure = IllegalStateException("Offline"))

            val collector = backgroundScope.launch(dispatcher) { store.uiState.collect {} }

            store.dispatch(SendriftAction.SendFiles(peerMac, sampleItems(1)))
            scope.advanceUntilIdle()

            store.dispatch(SendriftAction.SyncNow)
            scope.advanceUntilIdle()

            val failed = assertIs<SyncUiState.Failed>(store.uiState.value.syncState)
            assertEquals("You appear to be offline. Your history will sync when you’re back online.", failed.message)
            assertEquals(1, failed.pendingCount)
            assertEquals(
                SendriftUiEvent.Message("You appear to be offline. Your history will sync when you’re back online."),
                store.events.first(),
            )

            collector.cancel()
            store.clear()
        }

    @Test
    fun `resubscribing uiState after WhileSubscribed timeout retains discovered peers`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val scope = TestScope(dispatcher)
            val (store, _, _) = createStore(scope)

            val firstCollector = backgroundScope.launch(dispatcher) { store.uiState.collect {} }
            store.dispatch(SendriftAction.StartDiscovery)
            scope.advanceUntilIdle()
            assertEquals(listOf(peerMac), store.uiState.value.discoveredPeers)

            firstCollector.cancel()
            testScheduler.advanceTimeBy(6_000L)
            scope.advanceUntilIdle()

            val secondEmission = store.uiState.first { it.discoveredPeers.isNotEmpty() }
            assertEquals(listOf(peerMac), secondEmission.discoveredPeers)

            store.clear()
        }

    @Test
    fun `local-only store saves and deletes history without sync engine`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val scope = TestScope(dispatcher)
            var now = 20_000L
            val clock = { now.also { now += 100L } }
            val repo = FakeHistoryRepo()
            val discovery =
                object : LocalDiscoveryDriver {
                    override fun discoverPeers(): Flow<List<PeerDevice>> = flowOf(listOf(peerMac))

                    override suspend fun stop() = Unit
                }
            val transport =
                object : ChunkStreamTransport {
                    override fun sendSession(
                        session: TransferSession,
                        chunkSizeBytes: Int,
                    ): Flow<ChunkProgress> =
                        flow {
                            for (item in session.items) {
                                emit(ChunkProgress(item.id, item.sizeBytes, 55_000_000L))
                            }
                        }

                    override suspend fun pause(sessionId: String) = Unit

                    override suspend fun cancel(sessionId: String) = Unit
                }
            val machine =
                TransferStateMachine(
                    discoveryDriver = discovery,
                    transport = transport,
                    scope = scope,
                    historyRepository = repo,
                    clockMs = clock,
                    syncEngine = null,
                )
            val store =
                SendriftTransferStore(
                    stateMachine = machine,
                    historyRepository = repo,
                    pendingSyncQueue = null,
                    offlineSyncEngine = null,
                    parentScope = scope,
                )

            val collector = backgroundScope.launch(dispatcher) { store.uiState.collect {} }

            store.dispatch(SendriftAction.SendFiles(peerMac, sampleItems(2)))
            scope.advanceUntilIdle()

            assertEquals(2, store.uiState.value.historyRecords.size)
            assertEquals(0L, store.uiState.value.pendingSyncCount)

            val firstId =
                store.uiState.value.historyRecords
                    .first()
                    .id
            store.dispatch(SendriftAction.DeleteHistoryRecord(firstId))
            store.dispatch(SendriftAction.SyncNow)
            scope.advanceUntilIdle()

            assertEquals(1, store.uiState.value.historyRecords.size)
            assertEquals(0L, store.uiState.value.pendingSyncCount)
            assertIs<SyncUiState.Idle>(store.uiState.value.syncState)

            collector.cancel()
            store.clear()
        }
}
