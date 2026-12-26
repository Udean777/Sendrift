package id.sendrift.com.features.transfer

import id.sendrift.com.features.transfer.application.TransferStateMachine
import id.sendrift.com.features.transfer.data.ChunkedLoopbackTransport
import id.sendrift.com.features.transfer.domain.ChunkProgress
import id.sendrift.com.features.transfer.domain.ChunkStreamTransport
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.DiscoveryPermissionDeniedException
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.PeerOfferOutcome
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.RelayConnectionStatus
import id.sendrift.com.features.transfer.domain.RelayDiscovery
import id.sendrift.com.features.transfer.domain.TransferEndKind
import id.sendrift.com.features.transfer.domain.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.TransferHistoryRepository
import id.sendrift.com.features.transfer.domain.TransferIntent
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.domain.createTextTransferItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TransferStateMachineTest {
    private val samplePeer =
        PeerDevice(
            id = "p1",
            name = "MacBook Air",
            os = DeviceOS.MACOS,
            host = "192.168.1.10",
            port = 53317,
            isTrusted = true,
        )
    private val sampleItem =
        TransferItem(
            id = "f1",
            fileName = "photo.jpg",
            mimeType = "image/jpeg",
            sizeBytes = 1_000L,
        )

    private class FakeDiscovery(
        private val peers: List<PeerDevice>,
    ) : LocalDiscoveryDriver {
        var startCount = 0
        var stopCount = 0

        override fun discoverPeers(): Flow<List<PeerDevice>> {
            startCount++
            return flowOf(peers)
        }

        override suspend fun stop() {
            stopCount++
        }
    }

    private class FakeTransport(
        private val updates: List<ChunkProgress> = listOf(ChunkProgress("f1", 1_000L, 42_500_000L)),
        private val failure: Throwable? = null,
    ) : ChunkStreamTransport {
        override fun sendSession(
            session: TransferSession,
            chunkSizeBytes: Int,
        ): Flow<ChunkProgress> =
            flow {
                for (update in updates) {
                    emit(update)
                }
                if (failure != null) throw failure
            }

        override suspend fun pause(sessionId: String) = Unit

        override suspend fun cancel(sessionId: String) = Unit
    }

    private class FakePeerSessionTransport(
        private val beforeResponse: suspend () -> Unit = {},
        private val outgoingEvents: suspend (TransferSession) -> List<OutgoingTransferEvent> = { emptyList() },
    ) : PeerSessionTransport {
        val incomingEvents = MutableSharedFlow<IncomingServerEvent>(extraBufferCapacity = 16)
        val responses = mutableListOf<Triple<String, Boolean, Boolean>>()
        val cancelled = mutableListOf<String>()
        var serverStarted = false

        override fun observeIncomingEvents(): Flow<IncomingServerEvent> = incomingEvents

        override suspend fun startServer(preferredPort: Int): Int {
            serverStarted = true
            return preferredPort
        }

        override suspend fun stopServer() {
            serverStarted = false
        }

        override fun sendOfferAndStream(
            session: TransferSession,
            verificationCode: String,
            approvalTimeoutMs: Long,
            chunkSizeBytes: Int,
        ): Flow<OutgoingTransferEvent> =
            flow {
                for (event in outgoingEvents(session)) {
                    emit(event)
                }
            }

        override suspend fun respondToOffer(
            sessionId: String,
            accept: Boolean,
            busy: Boolean,
            reason: String?,
        ) {
            beforeResponse()
            responses.add(Triple(sessionId, accept, busy))
        }

        override suspend fun cancelSession(
            sessionId: String,
            reason: String?,
        ) {
            cancelled.add(sessionId)
        }
    }

    private class RecordingHistoryRepository : TransferHistoryRepository {
        val saved = MutableStateFlow<List<TransferHistoryRecord>>(emptyList())

        override fun observeAll(): Flow<List<TransferHistoryRecord>> = saved

        override fun observeByStatus(status: TransferRecordStatus): Flow<List<TransferHistoryRecord>> =
            saved.map { list -> list.filter { it.status == status } }

        override fun search(query: String): Flow<List<TransferHistoryRecord>> = saved

        override suspend fun save(record: TransferHistoryRecord) {
            saved.value = saved.value + record
        }

        override suspend fun deleteById(id: String) {
            saved.value = saved.value.filterNot { it.id == id }
        }

        override suspend fun clearAll() {
            saved.value = emptyList()
        }
    }

    @Test
    fun `room changes wait for transfers without restarting native discovery`() =
        runTest {
            val discovery = FakeDiscovery(listOf(samplePeer))
            val roomChanges = mutableListOf<String?>()
            val relay =
                object : RelayDiscovery {
                    override val connectionStatus = MutableStateFlow(RelayConnectionStatus.CONNECTED)

                    override fun normalizeRoomCode(rawCode: String): String? =
                        when (rawCode) {
                            " ab12cd " -> "AB12CD"
                            "https://example.test/app#invite=opaque" -> "opaque"
                            else -> null
                        }

                    override fun switchRoom(code: String?) {
                        roomChanges.add(code)
                    }
                }
            val machine =
                TransferStateMachine(
                    discovery,
                    FakeTransport(),
                    backgroundScope,
                    relayDiscovery = relay,
                )

            machine.dispatch(TransferIntent.StartDiscovery)
            runCurrent()
            assertEquals(null, machine.relayRoom.value.code)

            machine.dispatch(TransferIntent.SetRelayRoom("invalid"))
            assertTrue(roomChanges.isEmpty())

            machine.dispatch(TransferIntent.SetRelayRoom(" ab12cd "))
            assertEquals(listOf("AB12CD"), roomChanges.toList())
            machine.dispatch(TransferIntent.SetRelayRoom("https://example.test/app#invite=opaque"))
            assertEquals(listOf("AB12CD", "opaque"), roomChanges.toList())
            assertEquals("opaque", machine.relayRoom.value.code)
            machine.dispatch(TransferIntent.PrepareOutgoingTransfer(samplePeer, listOf(sampleItem)))
            val transfer = assertIs<TransferState.ConfirmingSend>(machine.state.value)
            machine.dispatch(TransferIntent.SetRelayRoom(null))
            runCurrent()
            assertEquals("opaque", machine.relayRoom.value.code)
            assertEquals(listOf("AB12CD", "opaque"), roomChanges.toList())
            assertTrue(machine.relayRoom.value.pending != null)

            machine.dispatch(TransferIntent.ConfirmOutgoingTransfer(transfer.session.sessionId))
            runCurrent()

            assertIs<TransferState.Completed>(machine.state.value)
            assertEquals(listOf("AB12CD", "opaque", null), roomChanges.toList())
            assertEquals(null, machine.relayRoom.value.code)
            assertEquals(null, machine.relayRoom.value.pending)
            assertEquals(listOf(samplePeer), machine.cachedPeers.value)
            assertEquals(1, discovery.startCount)
            assertEquals(0, discovery.stopCount)
        }

    @Test
    fun `rename refreshes active discovery and applies the current name when discovery restarts`() =
        runTest {
            val advertisedNames = mutableListOf<String>()
            val discovery =
                object : LocalDiscoveryDriver {
                    private var localName = "Original"

                    override fun discoverPeers(): Flow<List<PeerDevice>> =
                        flow {
                            advertisedNames.add(localName)
                            emit(emptyList())
                            awaitCancellation()
                        }

                    override suspend fun stop() = Unit

                    override fun updateLocalDeviceName(name: String) {
                        localName = name
                    }
                }
            val machine = TransferStateMachine(discovery, FakeTransport(), backgroundScope)

            machine.dispatch(TransferIntent.StartDiscovery)
            runCurrent()
            machine.dispatch(TransferIntent.UpdateDeviceName(" Renamed "))
            runCurrent()
            assertEquals(listOf("Original", "Renamed"), advertisedNames)

            machine.dispatch(TransferIntent.StopDiscovery)
            runCurrent()
            machine.dispatch(TransferIntent.UpdateDeviceName("Next name"))
            runCurrent()
            assertEquals(listOf("Original", "Renamed"), advertisedNames)

            machine.dispatch(TransferIntent.StartDiscovery)
            runCurrent()
            assertEquals(listOf("Original", "Renamed", "Next name"), advertisedNames)
        }

    @Test
    fun `discovery emits peers and outgoing transfer completes and persists history`() =
        runTest {
            val scope = TestScope(StandardTestDispatcher(testScheduler))
            val history = RecordingHistoryRepository()
            var now = 1_000L
            val machine =
                TransferStateMachine(
                    discoveryDriver = FakeDiscovery(listOf(samplePeer)),
                    transport = FakeTransport(),
                    scope = scope,
                    historyRepository = history,
                    clockMs = { now.also { now += 250L } },
                )

            machine.dispatch(TransferIntent.StartDiscovery)
            scope.advanceUntilIdle()

            val discovering = assertIs<TransferState.Discovering>(machine.state.value)
            assertEquals(1, discovering.peers.size)

            machine.dispatch(TransferIntent.SelectPeerAndSend(samplePeer, listOf(sampleItem)))
            scope.advanceUntilIdle()

            val completed = assertIs<TransferState.Completed>(machine.state.value)
            assertEquals(
                1f,
                completed.session.items
                    .first()
                    .progress,
            )
            assertEquals(1, history.saved.value.size)
            assertEquals(
                TransferRecordStatus.COMPLETED,
                history.saved.value
                    .single()
                    .status,
            )
        }

    @Test
    fun `foreground auto-discovery starts scanning and respects manual pause`() =
        runTest {
            val scope = TestScope(StandardTestDispatcher(testScheduler))
            val discovery = FakeDiscovery(listOf(samplePeer))
            val peerTransport = FakePeerSessionTransport()
            val machine =
                TransferStateMachine(
                    discoveryDriver = discovery,
                    transport = FakeTransport(),
                    scope = scope,
                    peerSessionTransport = peerTransport,
                )

            machine.dispatch(TransferIntent.SetForeground(true))
            scope.advanceUntilIdle()

            assertTrue(peerTransport.serverStarted)
            val scanning = assertIs<DiscoveryStatus.Scanning>(machine.discoveryStatus.value)
            assertEquals(listOf(samplePeer), scanning.peers)

            // Manual pause prevents foreground re-entry from auto-starting until user resumes
            machine.dispatch(TransferIntent.StopDiscovery)
            scope.advanceUntilIdle()
            assertIs<DiscoveryStatus.Idle>(machine.discoveryStatus.value)

            machine.dispatch(TransferIntent.SetForeground(false))
            scope.advanceUntilIdle()
            machine.dispatch(TransferIntent.SetForeground(true))
            scope.advanceUntilIdle()
            assertIs<DiscoveryStatus.Idle>(machine.discoveryStatus.value)

            machine.dispatch(TransferIntent.RefreshDiscovery)
            scope.advanceUntilIdle()
            assertIs<DiscoveryStatus.Scanning>(machine.discoveryStatus.value)
        }

    @Test
    fun `two-way confirmation on sender and receiver succeeds when accepted`() =
        runTest {
            val scope = TestScope(StandardTestDispatcher(testScheduler))
            val history = RecordingHistoryRepository()
            var now = 2_000L
            val peerTransport =
                FakePeerSessionTransport(
                    outgoingEvents = { session ->
                        listOf(
                            OutgoingTransferEvent.WaitingForApproval,
                            OutgoingTransferEvent.PeerAccepted,
                            OutgoingTransferEvent.Progress(ChunkProgress(sampleItem.id, 1_000L, 80_000_000L)),
                            OutgoingTransferEvent.Completed(
                                session.items.map { it.copy(bytesTransferred = it.sizeBytes) },
                            ),
                        )
                    },
                )
            val machine =
                TransferStateMachine(
                    discoveryDriver = FakeDiscovery(listOf(samplePeer)),
                    transport = FakeTransport(),
                    scope = scope,
                    historyRepository = history,
                    clockMs = { now.also { now += 100L } },
                    peerSessionTransport = peerTransport,
                )

            machine.dispatch(TransferIntent.PrepareOutgoingTransfer(samplePeer, listOf(sampleItem)))
            val confirming = assertIs<TransferState.ConfirmingSend>(machine.state.value)

            machine.dispatch(TransferIntent.ConfirmOutgoingTransfer(confirming.session.sessionId))
            scope.advanceUntilIdle()

            val completed = assertIs<TransferState.Completed>(machine.state.value)
            assertEquals(
                1f,
                completed.session.items
                    .single()
                    .progress,
            )
            assertEquals(
                TransferRecordStatus.COMPLETED,
                history.saved.value
                    .single()
                    .status,
            )
        }

    @Test
    fun `sender confirmation cancel returns to idle without sending offer`() =
        runTest {
            val scope = TestScope(StandardTestDispatcher(testScheduler))
            val history = RecordingHistoryRepository()
            val machine =
                TransferStateMachine(
                    discoveryDriver = FakeDiscovery(emptyList()),
                    transport = FakeTransport(),
                    scope = scope,
                    historyRepository = history,
                )

            machine.dispatch(TransferIntent.PrepareOutgoingTransfer(samplePeer, listOf(sampleItem)))
            val confirming = assertIs<TransferState.ConfirmingSend>(machine.state.value)

            machine.dispatch(TransferIntent.CancelOutgoingConfirmation(confirming.session.sessionId))
            assertIs<TransferState.Idle>(machine.state.value)
            assertTrue(history.saved.value.isEmpty())
        }

    @Test
    fun `receiver decline returns sender to idle with message and cancelled history`() =
        runTest {
            val scope = TestScope(StandardTestDispatcher(testScheduler))
            val history = RecordingHistoryRepository()
            var now = 5_000L
            val peerTransport =
                FakePeerSessionTransport(
                    outgoingEvents = {
                        listOf(
                            OutgoingTransferEvent.WaitingForApproval,
                            OutgoingTransferEvent.Terminated(
                                PeerOfferOutcome.Declined("Declined by recipient"),
                            ),
                        )
                    },
                )
            val machine =
                TransferStateMachine(
                    discoveryDriver = FakeDiscovery(emptyList()),
                    transport = FakeTransport(),
                    scope = scope,
                    historyRepository = history,
                    clockMs = { now.also { now += 100L } },
                    peerSessionTransport = peerTransport,
                )

            machine.dispatch(TransferIntent.PrepareOutgoingTransfer(samplePeer, listOf(sampleItem)))
            val confirming = assertIs<TransferState.ConfirmingSend>(machine.state.value)
            machine.dispatch(TransferIntent.ConfirmOutgoingTransfer(confirming.session.sessionId))
            scope.advanceUntilIdle()

            assertIs<TransferState.Idle>(machine.state.value)
            assertEquals("MacBook Air declined the transfer.", machine.messages.first())
            assertEquals(TransferEndKind.DECLINED, machine.transferEndNotice.value?.kind)
            assertEquals(
                TransferRecordStatus.CANCELLED,
                history.saved.value
                    .single()
                    .status,
            )
        }

    @Test
    fun `live receiver prompts awaiting approval and auto-replies busy for concurrent offers`() =
        runTest {
            val scope = TestScope(StandardTestDispatcher(testScheduler))
            val history = RecordingHistoryRepository()
            val peerTransport = FakePeerSessionTransport()
            val machine =
                TransferStateMachine(
                    discoveryDriver = FakeDiscovery(emptyList()),
                    transport = FakeTransport(),
                    scope = scope,
                    historyRepository = history,
                    clockMs = { 10_000L },
                    peerSessionTransport = peerTransport,
                )

            machine.dispatch(TransferIntent.SetForeground(true))
            scope.runCurrent()

            val incoming1 = TransferSession("rx-live-1", samplePeer, listOf(sampleItem), isIncoming = true)
            peerTransport.incomingEvents.emit(
                IncomingServerEvent.OfferReceived(incoming1, "1234", 55_000L),
            )
            scope.runCurrent()

            val awaiting = assertIs<TransferState.AwaitingApproval>(machine.state.value)
            assertEquals("1234", awaiting.verificationCode)

            // Concurrent second offer should receive automatic BUSY reply
            val incoming2 = TransferSession("rx-live-2", samplePeer, listOf(sampleItem), isIncoming = true)
            peerTransport.incomingEvents.emit(
                IncomingServerEvent.OfferReceived(incoming2, "9999", 55_000L),
            )
            scope.runCurrent()
            assertTrue(peerTransport.responses.any { it.first == "rx-live-2" && !it.second && it.third })

            machine.dispatch(TransferIntent.AcceptTransfer("rx-live-1"))
            scope.runCurrent()
            assertTrue(peerTransport.responses.any { it.first == "rx-live-1" && it.second && !it.third })
            assertIs<TransferState.Transferring>(machine.state.value)

            val completion =
                IncomingServerEvent.ReceiveCompleted(
                    sessionId = "rx-live-1",
                    savedItems = listOf(sampleItem.copy(bytesTransferred = 1_000L, localUri = "file:///tmp/photo.jpg")),
                )
            peerTransport.incomingEvents.emit(completion)
            peerTransport.incomingEvents.emit(completion)
            scope.runCurrent()
            assertIs<TransferState.Completed>(machine.state.value)
            assertEquals(
                TransferRecordStatus.COMPLETED,
                history.saved.value
                    .single()
                    .status,
            )
        }

    @Test
    fun `offer and active receive survive background and stop after completion`() =
        runTest {
            val discovery = FakeDiscovery(emptyList())
            val peerTransport = FakePeerSessionTransport()
            val history = RecordingHistoryRepository()
            val machine =
                TransferStateMachine(
                    discovery,
                    FakeTransport(),
                    backgroundScope,
                    historyRepository = history,
                    peerSessionTransport = peerTransport,
                )

            machine.dispatch(TransferIntent.SetForeground(true))
            runCurrent()
            val offer = TransferSession("rx-continued", samplePeer, listOf(sampleItem), isIncoming = true)
            peerTransport.incomingEvents.emit(IncomingServerEvent.OfferReceived(offer, "1234", 0))
            runCurrent()

            machine.dispatch(TransferIntent.SetForeground(false))
            runCurrent()
            assertTrue(peerTransport.serverStarted)
            assertEquals(0, discovery.stopCount)

            machine.dispatch(TransferIntent.AcceptTransfer(offer.sessionId))
            runCurrent()
            assertIs<TransferState.Transferring>(machine.state.value)
            assertTrue(peerTransport.serverStarted)
            assertEquals(0, discovery.stopCount)

            peerTransport.incomingEvents.emit(IncomingServerEvent.ReceiveCompleted(offer.sessionId, listOf(sampleItem)))
            runCurrent()
            assertIs<TransferState.Completed>(machine.state.value)
            assertEquals(
                TransferRecordStatus.COMPLETED,
                history.saved.value
                    .single()
                    .status,
            )
            assertFalse(peerTransport.serverStarted)
            assertEquals(1, discovery.stopCount)

            machine.dispatch(TransferIntent.SetForeground(true))
            runCurrent()
            assertTrue(peerTransport.serverStarted)
            assertEquals(2, discovery.startCount)
        }

    @Test
    fun `background decline sends its response before stopping the listener`() =
        runTest {
            val responseGate = CompletableDeferred<Unit>()
            val discovery = FakeDiscovery(emptyList())
            val peerTransport = FakePeerSessionTransport(beforeResponse = { responseGate.await() })
            val machine = TransferStateMachine(discovery, FakeTransport(), backgroundScope, peerSessionTransport = peerTransport)

            machine.dispatch(TransferIntent.SetForeground(true))
            runCurrent()
            val offer = TransferSession("rx-decline", samplePeer, listOf(sampleItem), isIncoming = true)
            peerTransport.incomingEvents.emit(IncomingServerEvent.OfferReceived(offer, "1234", 0))
            runCurrent()

            machine.dispatch(TransferIntent.SetForeground(false))
            machine.dispatch(TransferIntent.DeclineTransfer(offer.sessionId))
            runCurrent()
            assertTrue(peerTransport.serverStarted)
            assertEquals(0, discovery.stopCount)

            responseGate.complete(Unit)
            runCurrent()
            assertEquals(listOf(Triple(offer.sessionId, false, false)), peerTransport.responses)
            assertFalse(peerTransport.serverStarted)
            assertEquals(1, discovery.stopCount)
        }

    @Test
    fun `stale offer actions cannot change another session or accept an expired offer twice`() =
        runTest {
            var now = 10_000L
            val peerTransport = FakePeerSessionTransport()
            val machine =
                TransferStateMachine(
                    FakeDiscovery(emptyList()),
                    FakeTransport(),
                    backgroundScope,
                    clockMs = { now },
                    peerSessionTransport = peerTransport,
                )
            machine.dispatch(TransferIntent.SetForeground(true))
            runCurrent()
            val offer = TransferSession("rx-current", samplePeer, listOf(sampleItem), isIncoming = true)
            peerTransport.incomingEvents.emit(IncomingServerEvent.OfferReceived(offer, "1234", 11_000L))
            runCurrent()

            machine.dispatch(TransferIntent.AcceptTransfer("rx-old"))
            machine.dispatch(TransferIntent.DeclineTransfer("rx-old"))
            machine.dispatch(TransferIntent.CancelTransfer("rx-old"))
            machine.dispatch(TransferIntent.InterruptTransfer("rx-old", "Background time expired"))
            runCurrent()
            assertEquals(offer.sessionId, assertIs<TransferState.AwaitingApproval>(machine.state.value).session.sessionId)
            assertTrue(peerTransport.responses.isEmpty())

            now = 11_000L
            machine.dispatch(TransferIntent.AcceptTransfer(offer.sessionId))
            machine.dispatch(TransferIntent.AcceptTransfer(offer.sessionId))
            runCurrent()
            assertIs<TransferState.Idle>(machine.state.value)
            assertEquals(listOf(Triple(offer.sessionId, false, false)), peerTransport.responses)
        }

    @Test
    fun `confirmed send keeps discovery alive while waiting for approval in background`() =
        runTest {
            val approval = CompletableDeferred<Unit>()
            val discovery = FakeDiscovery(emptyList())
            val peerTransport =
                FakePeerSessionTransport {
                    approval.await()
                    listOf(OutgoingTransferEvent.PeerAccepted, OutgoingTransferEvent.Completed(listOf(sampleItem)))
                }
            val machine = TransferStateMachine(discovery, FakeTransport(), backgroundScope, peerSessionTransport = peerTransport)
            machine.dispatch(TransferIntent.SetForeground(true))
            runCurrent()
            machine.dispatch(TransferIntent.PrepareOutgoingTransfer(samplePeer, listOf(sampleItem)))
            val confirmation = assertIs<TransferState.ConfirmingSend>(machine.state.value)
            machine.dispatch(TransferIntent.ConfirmOutgoingTransfer(confirmation.session.sessionId))
            machine.dispatch(TransferIntent.SetForeground(false))
            runCurrent()
            assertIs<TransferState.WaitingForPeerApproval>(machine.state.value)
            assertEquals(0, discovery.stopCount)

            approval.complete(Unit)
            runCurrent()
            assertIs<TransferState.Completed>(machine.state.value)
            assertEquals(1, discovery.stopCount)
            assertFalse(peerTransport.serverStarted)
        }

    @Test
    fun `live receiver times out awaiting approval and notifies sender`() =
        runTest {
            val scope = TestScope(StandardTestDispatcher(testScheduler))
            val history = RecordingHistoryRepository()
            val peerTransport = FakePeerSessionTransport()
            val machine =
                TransferStateMachine(
                    discoveryDriver = FakeDiscovery(emptyList()),
                    transport = FakeTransport(),
                    scope = scope,
                    historyRepository = history,
                    clockMs = { 10_000L },
                    peerSessionTransport = peerTransport,
                    approvalTimeoutMs = 5_000L,
                )

            machine.dispatch(TransferIntent.SetForeground(true))
            scope.runCurrent()

            val incoming = TransferSession("rx-timeout", samplePeer, listOf(sampleItem), isIncoming = true)
            peerTransport.incomingEvents.emit(
                IncomingServerEvent.OfferReceived(incoming, "4321", 15_000L),
            )
            scope.runCurrent()
            assertIs<TransferState.AwaitingApproval>(machine.state.value)

            scope.advanceUntilIdle()
            assertIs<TransferState.Idle>(machine.state.value)
            assertTrue(peerTransport.responses.any { it.first == "rx-timeout" && !it.second && !it.third })
            assertEquals(
                TransferRecordStatus.CANCELLED,
                history.saved.value
                    .single()
                    .status,
            )
        }

    @Test
    fun `pause and cancel return expected states`() =
        runTest {
            val scope = TestScope(StandardTestDispatcher(testScheduler))
            val history = RecordingHistoryRepository()
            val partialTransport = FakeTransport(updates = listOf(ChunkProgress("f1", 500L, 20_000_000L)))
            val machine =
                TransferStateMachine(
                    discoveryDriver = FakeDiscovery(emptyList()),
                    transport = partialTransport,
                    scope = scope,
                    historyRepository = history,
                )

            machine.dispatch(TransferIntent.SelectPeerAndSend(samplePeer, listOf(sampleItem)))
            scope.advanceUntilIdle()
            assertIs<TransferState.Transferring>(machine.state.value)

            val sessionId = (machine.state.value as TransferState.Transferring).session.sessionId
            machine.dispatch(TransferIntent.PauseTransfer(sessionId))
            assertIs<TransferState.Paused>(machine.state.value)

            machine.dispatch(TransferIntent.CancelTransfer(sessionId))
            scope.advanceUntilIdle()
            assertIs<TransferState.Idle>(machine.state.value)
            assertEquals(
                TransferRecordStatus.CANCELLED,
                history.saved.value
                    .single()
                    .status,
            )
        }

    @Test
    fun `incoming request awaits approval then completes on accept`() =
        runTest {
            val scope = TestScope(StandardTestDispatcher(testScheduler))
            val incomingSession =
                TransferSession(
                    sessionId = "rx-1",
                    peer = samplePeer,
                    items = listOf(sampleItem),
                    isIncoming = true,
                )
            val machine = TransferStateMachine(FakeDiscovery(emptyList()), FakeTransport(), scope)

            machine.dispatch(TransferIntent.ReceiveIncomingRequest(incomingSession))
            assertIs<TransferState.AwaitingApproval>(machine.state.value)

            machine.dispatch(TransferIntent.AcceptTransfer("rx-1"))
            scope.advanceUntilIdle()
            assertIs<TransferState.Completed>(machine.state.value)
        }

    @Test
    fun `transport failure transitions to retryable error and records failed history`() =
        runTest {
            val scope = TestScope(StandardTestDispatcher(testScheduler))
            val history = RecordingHistoryRepository()
            val failingTransport =
                FakeTransport(
                    updates = listOf(ChunkProgress("f1", 300L, 12_000_000L)),
                    failure = IllegalStateException("Socket closed"),
                )
            val machine =
                TransferStateMachine(
                    discoveryDriver = FakeDiscovery(emptyList()),
                    transport = failingTransport,
                    scope = scope,
                    historyRepository = history,
                )

            machine.dispatch(TransferIntent.SelectPeerAndSend(samplePeer, listOf(sampleItem)))
            scope.advanceUntilIdle()

            val error = assertIs<TransferState.Error>(machine.state.value)
            assertTrue(error.retryable)
            assertEquals("Connection lost during the transfer. Check your network and try again.", error.message)
            assertEquals(
                TransferRecordStatus.FAILED,
                history.saved.value
                    .single()
                    .status,
            )
            val failed = checkNotNull(error.session)
            assertEquals(samplePeer, failed.peer)
            machine.dispatch(TransferIntent.RetryOutgoingTransfer("incorrect-session", samplePeer))
            assertIs<TransferState.Error>(machine.state.value)
            machine.dispatch(TransferIntent.RetryOutgoingTransfer(failed.sessionId, samplePeer))
            val retry = assertIs<TransferState.ConfirmingSend>(machine.state.value)
            assertTrue(retry.session.sessionId != failed.sessionId)
            val retriedItem = retry.session.items.single()
            assertEquals(0L, retriedItem.bytesTransferred)
        }

    @Test
    fun `chunked loopback transport streams payload in fixed chunks`() =
        runTest {
            val transport = ChunkedLoopbackTransport(tickDelayMs = 0L)
            val item = sampleItem.copy(sizeBytes = 150_000L)
            val session = TransferSession("tx-loop", samplePeer, listOf(item), isIncoming = false)

            val updates = transport.sendSession(session, chunkSizeBytes = 65_536).toList()

            assertEquals(3, updates.size)
            assertEquals(65_536L, updates[0].bytesTransferred)
            assertEquals(131_072L, updates[1].bytesTransferred)
            assertEquals(150_000L, updates[2].bytesTransferred)
        }

    @Test
    fun `chunked loopback transport throttles emissions for bulk streams`() =
        runTest {
            val transport =
                ChunkedLoopbackTransport(
                    tickDelayMs = 50L,
                    bulkStreamingThresholdBytes = 1_000_000L,
                    bulkProgressEmitIntervalChunks = 8,
                )
            val totalSize = 65_536L * 20L
            val item = sampleItem.copy(sizeBytes = totalSize)
            val session = TransferSession("tx-bulk", samplePeer, listOf(item), isIncoming = false)

            val updates = transport.sendSession(session, chunkSizeBytes = 65_536).toList()

            assertEquals(3, updates.size) // chunk 8, chunk 16, and completion at chunk 20
            assertEquals(totalSize, updates.last().bytesTransferred)
        }

    @Test
    fun `text transfer preserves inline content and kind through completion`() =
        runTest {
            val scope = TestScope(StandardTestDispatcher(testScheduler))
            val history = RecordingHistoryRepository()
            val textItem = createTextTransferItem("txt-1", "https://sendrift.id/share")
            val machine =
                TransferStateMachine(
                    discoveryDriver = FakeDiscovery(emptyList()),
                    transport = ChunkedLoopbackTransport(tickDelayMs = 0L),
                    scope = scope,
                    historyRepository = history,
                )

            machine.dispatch(TransferIntent.PrepareOutgoingTransfer(samplePeer, listOf(textItem)))
            val confirming = assertIs<TransferState.ConfirmingSend>(machine.state.value)
            assertEquals(
                TransferItemKind.LINK,
                confirming.session.items
                    .single()
                    .kind,
            )

            machine.dispatch(TransferIntent.ConfirmOutgoingTransfer(confirming.session.sessionId))
            scope.advanceUntilIdle()

            val completed = assertIs<TransferState.Completed>(machine.state.value)
            val doneItem = completed.session.items.single()
            assertEquals(TransferItemKind.LINK, doneItem.kind)
            assertEquals("https://sendrift.id/share", doneItem.textContent)
            val savedRecord = history.saved.value.single()
            assertEquals("Link (sendrift.id)", savedRecord.fileName)
            assertEquals(TransferItemKind.LINK, savedRecord.itemKind)
            assertEquals("https://sendrift.id/share", savedRecord.textContent)
        }

    @Test
    fun `decline and cancel record accurate elapsed durationMs`() =
        runTest {
            val scope = TestScope(StandardTestDispatcher(testScheduler))
            val history = RecordingHistoryRepository()
            val peerTransport = FakePeerSessionTransport()
            var now = 10_000L
            val machine =
                TransferStateMachine(
                    discoveryDriver = FakeDiscovery(emptyList()),
                    transport = FakeTransport(updates = listOf(ChunkProgress("f1", 500L, 20_000_000L))),
                    scope = scope,
                    historyRepository = history,
                    clockMs = { now },
                    peerSessionTransport = peerTransport,
                )

            machine.dispatch(TransferIntent.SetForeground(true))
            scope.runCurrent()

            val incoming = TransferSession("rx-duration", samplePeer, listOf(sampleItem), isIncoming = true)
            peerTransport.incomingEvents.emit(
                IncomingServerEvent.OfferReceived(incoming, "1111", 55_000L),
            )
            scope.runCurrent()

            now = 11_500L
            machine.dispatch(TransferIntent.DeclineTransfer("rx-duration"))
            scope.advanceUntilIdle()
            assertEquals(1_500L, history.saved.value[0].durationMs)

            now = 20_000L
            machine.dispatch(TransferIntent.SelectPeerAndSend(samplePeer, listOf(sampleItem)))
            scope.advanceUntilIdle()
            val transferring = assertIs<TransferState.Transferring>(machine.state.value)

            now = 21_500L
            machine.dispatch(TransferIntent.CancelTransfer(transferring.session.sessionId))
            scope.advanceUntilIdle()
            assertEquals(1_500L, history.saved.value[1].durationMs)
        }

    @Test
    fun `pause and resume on live peer session never invoke loopback fallback`() =
        runTest {
            val scope = TestScope(StandardTestDispatcher(testScheduler))
            var loopbackSendCount = 0
            var loopbackPauseCount = 0
            val recordingLoopback =
                object : ChunkStreamTransport {
                    override fun sendSession(
                        session: TransferSession,
                        chunkSizeBytes: Int,
                    ): Flow<ChunkProgress> =
                        flow {
                            loopbackSendCount++
                        }

                    override suspend fun pause(sessionId: String) {
                        loopbackPauseCount++
                    }

                    override suspend fun cancel(sessionId: String) = Unit
                }
            val holdStream = CompletableDeferred<Unit>()
            val peerTransport =
                object : PeerSessionTransport {
                    override fun observeIncomingEvents(): Flow<IncomingServerEvent> = flowOf()

                    override suspend fun startServer(preferredPort: Int): Int = preferredPort

                    override suspend fun stopServer() = Unit

                    override fun sendOfferAndStream(
                        session: TransferSession,
                        verificationCode: String,
                        approvalTimeoutMs: Long,
                        chunkSizeBytes: Int,
                    ): Flow<OutgoingTransferEvent> =
                        flow {
                            emit(OutgoingTransferEvent.WaitingForApproval)
                            emit(OutgoingTransferEvent.PeerAccepted)
                            emit(OutgoingTransferEvent.Progress(ChunkProgress(sampleItem.id, 500L, 10_000_000L)))
                            holdStream.await()
                        }

                    override suspend fun respondToOffer(
                        sessionId: String,
                        accept: Boolean,
                        busy: Boolean,
                        reason: String?,
                    ) = Unit

                    override suspend fun cancelSession(
                        sessionId: String,
                        reason: String?,
                    ) = Unit
                }

            val machine =
                TransferStateMachine(
                    discoveryDriver = FakeDiscovery(emptyList()),
                    transport = recordingLoopback,
                    scope = scope,
                    peerSessionTransport = peerTransport,
                )

            machine.dispatch(TransferIntent.PrepareOutgoingTransfer(samplePeer, listOf(sampleItem)))
            val confirming = assertIs<TransferState.ConfirmingSend>(machine.state.value)
            machine.dispatch(TransferIntent.ConfirmOutgoingTransfer(confirming.session.sessionId))
            scope.runCurrent()

            val transferring = assertIs<TransferState.Transferring>(machine.state.value)
            assertFalse(transferring.canPause)

            machine.dispatch(TransferIntent.PauseTransfer(confirming.session.sessionId))
            machine.dispatch(TransferIntent.ResumeTransfer(confirming.session.sessionId))
            scope.runCurrent()

            assertIs<TransferState.Transferring>(machine.state.value)
            assertEquals(0, loopbackPauseCount)
            assertEquals(0, loopbackSendCount)
            assertEquals("You can’t pause this transfer.", machine.messages.first())
            holdStream.complete(Unit)
            scope.advanceUntilIdle()
        }

    @Test
    fun `cancelling foreground while startServer is pending does not emit error message`() =
        runTest {
            val scope = TestScope(StandardTestDispatcher(testScheduler))
            val peerTransport =
                object : PeerSessionTransport {
                    override fun observeIncomingEvents(): Flow<IncomingServerEvent> = flowOf()

                    override suspend fun startServer(preferredPort: Int): Int = awaitCancellation()

                    override suspend fun stopServer() = Unit

                    override fun sendOfferAndStream(
                        session: TransferSession,
                        verificationCode: String,
                        approvalTimeoutMs: Long,
                        chunkSizeBytes: Int,
                    ): Flow<OutgoingTransferEvent> = flowOf()

                    override suspend fun respondToOffer(
                        sessionId: String,
                        accept: Boolean,
                        busy: Boolean,
                        reason: String?,
                    ) = Unit

                    override suspend fun cancelSession(
                        sessionId: String,
                        reason: String?,
                    ) = Unit
                }
            val machine =
                TransferStateMachine(
                    discoveryDriver = FakeDiscovery(emptyList()),
                    transport = FakeTransport(),
                    scope = scope,
                    peerSessionTransport = peerTransport,
                )
            val messages = mutableListOf<String>()
            val collector =
                backgroundScope.launch(StandardTestDispatcher(testScheduler)) {
                    machine.messages.collect { messages.add(it) }
                }

            machine.dispatch(TransferIntent.SetForeground(true))
            scope.runCurrent()
            machine.dispatch(TransferIntent.SetForeground(false))
            scope.advanceUntilIdle()

            assertTrue(messages.isEmpty())
            collector.cancel()
        }

    @Test
    fun `discovery permission denied exception maps directly without string matching`() =
        runTest {
            val scope = TestScope(StandardTestDispatcher(testScheduler))
            val failingDiscovery =
                object : LocalDiscoveryDriver {
                    override fun discoverPeers(): Flow<List<PeerDevice>> =
                        flow {
                            throw DiscoveryPermissionDeniedException("Local network blocked")
                        }

                    override suspend fun stop() = Unit
                }
            val machine =
                TransferStateMachine(
                    discoveryDriver = failingDiscovery,
                    transport = FakeTransport(),
                    scope = scope,
                )

            machine.dispatch(TransferIntent.StartDiscovery)
            scope.advanceUntilIdle()

            val denied = assertIs<DiscoveryStatus.PermissionDenied>(machine.discoveryStatus.value)
            assertEquals("Allow local network access so Sendrift can find nearby devices.", denied.message)
        }
}
