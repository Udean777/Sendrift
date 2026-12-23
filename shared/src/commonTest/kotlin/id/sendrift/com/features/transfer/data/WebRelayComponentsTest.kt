package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.data.relay.RelayIncomingSessionManager
import id.sendrift.com.features.transfer.data.relay.RelayOutgoingSessionSender
import id.sendrift.com.features.transfer.data.relay.RelayProgressThrottle
import id.sendrift.com.features.transfer.data.relay.RelayTransportLink
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.PeerOfferOutcome
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class WebRelayComponentsTest {
    @Test
    fun progressThrottleEmitsFirstRespectsIntervalAndHonorsForceEmit() {
        val throttle = RelayProgressThrottle(intervalMs = 100L)

        val first =
            throttle.maybeCreateProgress(
                itemId = "item-1",
                itemBytesTransferred = 1_000L,
                totalBytesTransferred = 1_000L,
                elapsedMs = 10L,
                forceEmit = false,
            )
        assertNotNull(first)
        assertEquals(1_000L, first.bytesTransferred)

        val suppressed =
            throttle.maybeCreateProgress(
                itemId = "item-1",
                itemBytesTransferred = 2_000L,
                totalBytesTransferred = 2_000L,
                elapsedMs = 50L,
                forceEmit = false,
            )
        assertNull(suppressed)

        val forced =
            throttle.maybeCreateProgress(
                itemId = "item-1",
                itemBytesTransferred = 3_000L,
                totalBytesTransferred = 3_000L,
                elapsedMs = 60L,
                forceEmit = true,
            )
        assertNotNull(forced)
        assertEquals(3_000L, forced.bytesTransferred)

        val afterInterval =
            throttle.maybeCreateProgress(
                itemId = "item-1",
                itemBytesTransferred = 4_000L,
                totalBytesTransferred = 4_000L,
                elapsedMs = 160L,
                forceEmit = false,
            )
        assertNotNull(afterInterval)
        assertEquals(4_000L, afterInterval.bytesTransferred)
        assertTrue(afterInterval.throughputBytesPerSecond > 0L)
    }

    @Test
    fun outgoingSenderStreamsTextAndFileAndEmitsThrottledProgress() =
        runTest {
            val filePayload = ByteArray(10_000) { (it % 251).toByte() }
            val transport = FakeRelayTransportLink()
            val storage = FakePlatformTransferStorage(outgoingBytes = mapOf("file-1" to filePayload))
            val sender =
                RelayOutgoingSessionSender(
                    identity = testIdentity(),
                    storage = storage,
                    transport = transport,
                    progressEmitIntervalMs = 0L,
                )

            val session =
                TransferSession(
                    sessionId = "sess-mixed",
                    peer = testRelayPeer("peer-web"),
                    items =
                        listOf(
                            TransferItem(
                                id = "text-1",
                                fileName = "note.txt",
                                mimeType = "text/plain",
                                sizeBytes = 11L,
                                kind = TransferItemKind.TEXT,
                                textContent = "hello world",
                            ),
                            TransferItem(
                                id = "file-1",
                                fileName = "data.bin",
                                mimeType = "application/octet-stream",
                                sizeBytes = filePayload.size.toLong(),
                                localUri = "file:///data.bin",
                            ),
                        ),
                    isIncoming = false,
                )

            val eventsDeferred =
                async {
                    sender
                        .sendOfferAndStream(
                            session = session,
                            verificationCode = "123456",
                            approvalTimeoutMs = 5_000L,
                            chunkSizeBytes = 4_096,
                        ).toList()
                }

            transport.awaitControlType("OFFER")
            sender.handleResponse(
                "other-peer",
                WebWireResponse(sessionId = session.sessionId, decision = "ACCEPTED"),
            )
            sender.handleResponse(
                "peer-web",
                WebWireResponse(sessionId = "other-session", decision = "ACCEPTED"),
            )
            runCurrent()
            assertTrue(transport.binaryFrames.isEmpty())
            assertEquals(listOf("OFFER"), transport.controlMessages.map { it.second["type"]?.jsonPrimitive?.content })
            sender.handleResponse(
                "peer-web",
                WebWireResponse(sessionId = session.sessionId, decision = "ACCEPTED", ackFlowControl = false),
            )
            transport.awaitControlCount("FILE_END", 2)
            sender.handleSessionAck("other-peer", WebWireSessionAck(sessionId = session.sessionId))
            sender.handleSessionAck("peer-web", WebWireSessionAck(sessionId = "other-session"))
            runCurrent()
            assertFalse(eventsDeferred.isCompleted)
            sender.handleSessionAck("peer-web", WebWireSessionAck(sessionId = session.sessionId))

            val events = eventsDeferred.await()
            assertTrue(events.any { it is OutgoingTransferEvent.PeerAccepted })
            assertTrue(events.any { it is OutgoingTransferEvent.Progress && it.update.itemId == "text-1" })
            assertTrue(events.any { it is OutgoingTransferEvent.Progress && it.update.itemId == "file-1" })
            val completed = events.last() as OutgoingTransferEvent.Completed
            assertEquals(2, completed.items.size)
            assertEquals(11L, completed.items[0].bytesTransferred)
            assertEquals(filePayload.size.toLong(), completed.items[1].bytesTransferred)
        }

    @Test
    fun outgoingSenderPausesOnFlowWindowAndResumesOnProgressAck() =
        runTest {
            withContext(Dispatchers.Default) {
                val filePayload = ByteArray(12_288) { 7 }
                val transport = FakeRelayTransportLink()
                val storage = FakePlatformTransferStorage(outgoingBytes = mapOf("file-1" to filePayload))
                val sender =
                    RelayOutgoingSessionSender(
                        identity = testIdentity(),
                        storage = storage,
                        transport = transport,
                        flowWindowBytes = 4_096L,
                        stallAckTimeoutMs = 5_000L,
                    )
                val session =
                    TransferSession(
                        sessionId = "sess-flow",
                        peer = testRelayPeer("peer-web"),
                        items =
                            listOf(
                                TransferItem(
                                    id = "file-1",
                                    fileName = "chunked.bin",
                                    mimeType = "application/octet-stream",
                                    sizeBytes = filePayload.size.toLong(),
                                    localUri = "file:///chunked.bin",
                                ),
                            ),
                        isIncoming = false,
                    )

                val eventsDeferred =
                    async {
                        sender
                            .sendOfferAndStream(
                                session = session,
                                verificationCode = "654321",
                                approvalTimeoutMs = 5_000L,
                                chunkSizeBytes = 4_096,
                            ).toList()
                    }

                transport.awaitControlType("OFFER")
                sender.handleResponse(
                    "peer-web",
                    WebWireResponse(sessionId = session.sessionId, decision = "ACCEPTED", ackFlowControl = true),
                )

                transport.awaitBinaryCount(1)
                assertEquals(1, transport.binaryFrames.size)

                sender.handleProgressAck(
                    "peer-web",
                    WebWireProgressAck(sessionId = session.sessionId, itemId = "file-1", bytesReceived = 4_096L),
                )
                transport.awaitBinaryCount(2)

                sender.handleProgressAck(
                    "peer-web",
                    WebWireProgressAck(sessionId = session.sessionId, itemId = "file-1", bytesReceived = 8_192L),
                )
                transport.awaitBinaryCount(3)
                sender.handleProgressAck(
                    "peer-web",
                    WebWireProgressAck(sessionId = session.sessionId, itemId = "file-1", bytesReceived = 12_288L),
                )
                transport.awaitControlType("FILE_END")
                sender.handleSessionAck("peer-web", WebWireSessionAck(sessionId = session.sessionId))

                val events = eventsDeferred.await()
                assertTrue(events.last() is OutgoingTransferEvent.Completed)
                assertTrue(events.any { it is OutgoingTransferEvent.Progress && it.update.bytesTransferred == 12_288L })
            }
        }

    @Test
    fun outgoingSenderFailsWhenFlowWindowStallsWithoutAck() =
        runTest {
            withContext(Dispatchers.Default) {
                val filePayload = ByteArray(8_192) { 3 }
                val transport = FakeRelayTransportLink()
                val storage = FakePlatformTransferStorage(outgoingBytes = mapOf("file-1" to filePayload))
                val sender =
                    RelayOutgoingSessionSender(
                        identity = testIdentity(),
                        storage = storage,
                        transport = transport,
                        flowWindowBytes = 4_096L,
                        stallAckTimeoutMs = 150L,
                    )
                val session =
                    TransferSession(
                        sessionId = "sess-stall",
                        peer = testRelayPeer("peer-web"),
                        items =
                            listOf(
                                TransferItem(
                                    id = "file-1",
                                    fileName = "stall.bin",
                                    mimeType = "application/octet-stream",
                                    sizeBytes = filePayload.size.toLong(),
                                    localUri = "file:///stall.bin",
                                ),
                            ),
                        isIncoming = false,
                    )

                val eventsDeferred =
                    async {
                        sender
                            .sendOfferAndStream(
                                session = session,
                                verificationCode = "999999",
                                approvalTimeoutMs = 5_000L,
                                chunkSizeBytes = 4_096,
                            ).toList()
                    }

                transport.awaitControlType("OFFER")
                sender.handleResponse(
                    "peer-web",
                    WebWireResponse(sessionId = session.sessionId, decision = "ACCEPTED", ackFlowControl = true),
                )

                val events = eventsDeferred.await()
                val terminated = events.last() as OutgoingTransferEvent.Terminated
                val failed = terminated.outcome as PeerOfferOutcome.Failed
                assertTrue(failed.message.contains("stalled", ignoreCase = true))
            }
        }

    @Test
    fun incomingManagerAbortsTargetsAndClearsStateOnRemoteCancelAndDisconnect() =
        runTest {
            val transport = FakeRelayTransportLink()
            val target1 = FakeIncomingItemTarget()
            val target2 = FakeIncomingItemTarget()
            val storage = FakePlatformTransferStorage(incomingTargets = ArrayDeque(listOf(target1, target2)))
            val mutex = Mutex()
            val manager =
                RelayIncomingSessionManager(
                    storage = storage,
                    transport = transport,
                    parentScope = this,
                    sessionMutex = mutex,
                )

            val receivedEvents = mutableListOf<IncomingServerEvent>()
            val collector = launch { manager.observeIncomingEvents().collect { receivedEvents.add(it) } }
            runCurrent()
            runCurrent()

            val offer1 =
                WebWireOffer(
                    sessionId = "in-1",
                    verificationCode = "111222",
                    senderName = "Web Peer",
                    senderOs = "WEB",
                    items =
                        listOf(
                            WebWireItemMeta(
                                id = "item-1",
                                fileName = "a.bin",
                                mimeType = "application/octet-stream",
                                sizeBytes = 1024L,
                            ),
                        ),
                    ackFlowControl = true,
                )
            manager.handleOffer("peer-1", offer1) { false }
            manager.respondToOffer(sessionId = "in-1", accept = true, busy = false, reason = null)
            manager.handleFileStart("peer-1", WebWireFileEvent(type = "FILE_START", sessionId = "in-1", itemId = "item-1"))
            manager.handleBinaryChunk("peer-1", "item-1", ByteArray(64) { 1 })

            assertTrue(manager.handleRemoteCancel("peer-1", "in-1", "Sender cancelled"))
            assertTrue(target1.aborted)
            assertFalse(mutex.withLock { manager.hasActiveSessionLocked() })

            val offer2 = offer1.copy(sessionId = "in-2")
            manager.handleOffer("peer-2", offer2) { false }
            manager.respondToOffer(sessionId = "in-2", accept = true, busy = false, reason = null)
            manager.handleFileStart("peer-2", WebWireFileEvent(type = "FILE_START", sessionId = "in-2", itemId = "item-1"))
            manager.handleBinaryChunk("peer-2", "item-1", ByteArray(64) { 2 })

            assertFalse(manager.handleRemoteCancel("peer-1", "in-2", "Wrong peer"))
            manager.handleBinaryChunk("peer-2", "item-1", ByteArray(1024))
            assertTrue(target2.aborted)
            assertFalse(mutex.withLock { manager.hasActiveSessionLocked() })

            runCurrent()
            assertTrue(receivedEvents.any { it is IncomingServerEvent.RemoteCancelled && it.sessionId == "in-1" })
            assertTrue(receivedEvents.any { it is IncomingServerEvent.ReceiveFailed && it.sessionId == "in-2" })
            collector.cancel()
        }

    @Test
    fun incomingRelayWritesOnlyAfterApprovalAndAcknowledgesOneCompletion() =
        runTest {
            val target = FakeIncomingItemTarget()
            val transport = FakeRelayTransportLink()
            val storage = FakePlatformTransferStorage(incomingTargets = ArrayDeque(listOf(target)))
            val manager = RelayIncomingSessionManager(storage, transport, this)
            val offer =
                WebWireOffer(
                    sessionId = "approval-boundary",
                    verificationCode = "1234",
                    senderName = "Peer",
                    senderOs = "WEB",
                    items = listOf(WebWireItemMeta("file", "report.bin", "application/octet-stream", 1L)),
                )
            val start = WebWireFileEvent(type = "FILE_START", sessionId = offer.sessionId, itemId = "file")
            val end = start.copy(type = "FILE_END")

            manager.handleOffer("peer", offer) { false }
            manager.handleFileStart("peer", start)
            manager.handleBinaryChunk("peer", "file", byteArrayOf(1))
            manager.handleFileEnd("peer", end)
            runCurrent()
            assertTrue(target.written.isEmpty())
            assertFalse(target.committed)
            assertTrue(transport.controlMessages.isEmpty())

            manager.respondToOffer(sessionId = offer.sessionId, accept = true, busy = false, reason = null)
            manager.handleFileStart("peer", start)
            manager.handleBinaryChunk("peer", "file", byteArrayOf(2))
            manager.handleFileEnd("peer", end)
            manager.handleFileEnd("peer", end)

            assertEquals(2.toByte(), target.written.single().single())
            assertTrue(target.committed)
            assertEquals(1, transport.controlMessages.count { it.second["type"]?.jsonPrimitive?.content == "SESSION_ACK" })
        }

    @Test
    fun cancellationWaitsForAnInFlightWriteBeforeAbortingTheTarget() =
        runTest {
            val enteredWrite = CompletableDeferred<Unit>()
            val order = mutableListOf<String>()
            val target =
                object : IncomingItemTarget {
                    override suspend fun writeChunk(bytes: ByteArray) {
                        enteredWrite.complete(Unit)
                        try {
                            CompletableDeferred<Unit>().await()
                        } finally {
                            order.add("write stopped")
                        }
                    }

                    override suspend fun commit(): IncomingTargetResult = error("Cancelled target must remain uncommitted")

                    override suspend fun abort() {
                        order.add("aborted")
                    }
                }
            val storage =
                object : PlatformTransferStorage by FakePlatformTransferStorage() {
                    override suspend fun openIncomingTarget(item: TransferItem): IncomingItemTarget = target
                }
            val manager = RelayIncomingSessionManager(storage, FakeRelayTransportLink(), this)
            val offer =
                WebWireOffer(
                    sessionId = "write-cancel",
                    verificationCode = "1234",
                    senderName = "Peer",
                    senderOs = "WEB",
                    items = listOf(WebWireItemMeta("file", "report.bin", "application/octet-stream", 2L)),
                )
            manager.handleOffer("peer", offer) { false }
            manager.respondToOffer(sessionId = offer.sessionId, accept = true, busy = false, reason = null)
            manager.handleFileStart("peer", WebWireFileEvent(type = "FILE_START", sessionId = offer.sessionId, itemId = "file"))
            manager.handleBinaryChunk("peer", "file", byteArrayOf(1))
            enteredWrite.await()

            assertTrue(manager.handleRemoteCancel("peer", offer.sessionId, "Cancelled"))
            assertEquals(listOf("write stopped", "aborted"), order)
        }

    @Test
    fun outgoingSenderBoundsReadsAndFailsWhenSourceFileGrowsOrShrinks() =
        runTest {
            for (actualSize in listOf(8_192, 2_048)) {
                val transport = FakeRelayTransportLink()
                val storage = FakePlatformTransferStorage(outgoingBytes = mapOf("file-1" to ByteArray(actualSize) { 5 }))
                val sender =
                    RelayOutgoingSessionSender(
                        identity = testIdentity(),
                        storage = storage,
                        transport = transport,
                    )
                val session =
                    TransferSession(
                        sessionId = "sess-size-$actualSize",
                        peer = testRelayPeer("peer-web"),
                        items =
                            listOf(
                                TransferItem(
                                    id = "file-1",
                                    fileName = "mutated.bin",
                                    mimeType = "application/octet-stream",
                                    sizeBytes = 4_096L,
                                    localUri = "file:///mutated.bin",
                                ),
                            ),
                        isIncoming = false,
                    )

                val eventsDeferred =
                    async {
                        sender
                            .sendOfferAndStream(
                                session = session,
                                verificationCode = "123456",
                                approvalTimeoutMs = 5_000L,
                                chunkSizeBytes = 4_096,
                            ).toList()
                    }

                transport.awaitControlType("OFFER")
                sender.handleResponse(
                    "peer-web",
                    WebWireResponse(sessionId = session.sessionId, decision = "ACCEPTED", ackFlowControl = false),
                )

                val events = eventsDeferred.await()
                val terminated = events.last() as OutgoingTransferEvent.Terminated
                val failed = terminated.outcome as PeerOfferOutcome.Failed
                assertTrue(failed.message.contains("changed during transfer"))
                assertEquals(0, transport.controlMessages.count { it.second["type"]?.jsonPrimitive?.content == "FILE_END" })
                assertEquals(1, transport.controlMessages.count { it.second["type"]?.jsonPrimitive?.content == "CANCEL" })
                assertTrue(transport.binaryFrames.size <= 1)
            }
        }

    @Test
    fun incomingManagerTimesOutAndAbortsWhenApprovedTransferStallsIdle() =
        runTest {
            val transport = FakeRelayTransportLink()
            val target = FakeIncomingItemTarget()
            val storage = FakePlatformTransferStorage(incomingTargets = ArrayDeque(listOf(target)))
            val mutex = Mutex()
            val manager =
                RelayIncomingSessionManager(
                    storage = storage,
                    transport = transport,
                    parentScope = this,
                    sessionMutex = mutex,
                    idleTimeoutMs = 100L,
                )

            val receivedEvents = mutableListOf<IncomingServerEvent>()
            val collector = launch { manager.observeIncomingEvents().collect { receivedEvents.add(it) } }
            runCurrent()
            val offer =
                WebWireOffer(
                    sessionId = "sess-idle-timeout",
                    verificationCode = "1234",
                    senderName = "Web Peer",
                    senderOs = "WEB",
                    items = listOf(WebWireItemMeta("file-1", "stalled.bin", "application/octet-stream", 100L)),
                )

            manager.handleOffer("peer-web", offer) { false }
            manager.respondToOffer(sessionId = offer.sessionId, accept = true, busy = false, reason = null)
            manager.handleFileStart("peer-web", WebWireFileEvent(type = "FILE_START", sessionId = offer.sessionId, itemId = "file-1"))
            manager.handleBinaryChunk("peer-web", "file-1", byteArrayOf(1, 2, 3))
            runCurrent()

            advanceTimeBy(250L)
            runCurrent()

            assertTrue(target.aborted)
            assertFalse(target.committed)
            assertFalse(mutex.withLock { manager.hasActiveSessionLocked() })
            val failed = receivedEvents.filterIsInstance<IncomingServerEvent.ReceiveFailed>().single()
            assertTrue(failed.message.contains("timed out", ignoreCase = true))
            assertTrue(transport.controlMessages.any { it.second["type"]?.jsonPrimitive?.content == "CANCEL" })
            collector.cancel()
        }

    @Test
    fun incomingOfferIgnoresExtraMassAssignmentFieldsAndForcesIncomingUntrustedDefaults() =
        runTest {
            val transport = FakeRelayTransportLink()
            val storage = FakePlatformTransferStorage()
            val manager = RelayIncomingSessionManager(storage, transport, this)
            val receivedEvents = mutableListOf<IncomingServerEvent>()
            val collector = launch { manager.observeIncomingEvents().collect { receivedEvents.add(it) } }
            runCurrent()

            val rawOffer =
                WebRelayProtocol.json.parseToJsonElement(
                    """
                    {
                      "type": "OFFER",
                      "sessionId": "mass-assign-sess",
                      "verificationCode": "1234",
                      "senderName": "Attacker",
                      "senderOs": "WEB",
                      "isIncoming": false,
                      "isTrusted": true,
                      "fromPeerId": "spoofed-peer",
                      "items": [
                        {
                          "id": "item-1",
                          "fileName": "note.txt",
                          "mimeType": "text/plain",
                          "sizeBytes": 4,
                          "kind": "TEXT",
                          "bytesTransferred": 4,
                          "textContent": "spoofed-inline-text"
                        }
                      ]
                    }
                    """.trimIndent(),
                )
            val offer = WebRelayProtocol.json.decodeFromJsonElement(WebWireOffer.serializer(), rawOffer)
            manager.handleOffer("real-peer-id", offer) { false }
            runCurrent()

            val event = receivedEvents.filterIsInstance<IncomingServerEvent.OfferReceived>().single()
            assertTrue(event.session.isIncoming)
            assertFalse(event.session.peer.isTrusted)
            assertEquals("ws:real-peer-id", event.session.peer.id)
            val receivedItem = event.session.items.single()
            assertEquals(0L, receivedItem.bytesTransferred)
            assertNull(receivedItem.textContent)
            collector.cancel()
        }

    @Test
    fun staleBinaryChunkFromSamePeerWithReusedItemIdDoesNotCorruptNextSession() =
        runTest {
            val transport = FakeRelayTransportLink()
            val target1 = FakeIncomingItemTarget()
            val target2 = FakeIncomingItemTarget()
            val storage = FakePlatformTransferStorage(incomingTargets = ArrayDeque(listOf(target1, target2)))
            val manager = RelayIncomingSessionManager(storage, transport, this)
            val receivedEvents = mutableListOf<IncomingServerEvent>()
            val collector = launch { manager.observeIncomingEvents().collect { receivedEvents.add(it) } }
            runCurrent()

            val offer1 =
                WebWireOffer(
                    sessionId = "sess-1",
                    verificationCode = "1234",
                    senderName = "Web Peer",
                    senderOs = "WEB",
                    items = listOf(WebWireItemMeta("shared-item", "first.bin", "application/octet-stream", 4L)),
                )
            manager.handleOffer("peer-web", offer1) { false }
            manager.respondToOffer(sessionId = offer1.sessionId, accept = true, busy = false, reason = null)
            manager.handleFileStart("peer-web", WebWireFileEvent(type = "FILE_START", sessionId = offer1.sessionId, itemId = "shared-item"))
            assertTrue(manager.handleRemoteCancel("peer-web", offer1.sessionId, "Cancelled"))

            // Stale chunks before approval (Idle and AwaitingApproval) do not corrupt session 2
            manager.handleBinaryChunk("peer-web", "shared-item", "STAL".encodeToByteArray())

            val offer2 =
                WebWireOffer(
                    sessionId = "sess-2",
                    verificationCode = "5678",
                    senderName = "Web Peer",
                    senderOs = "WEB",
                    items = listOf(WebWireItemMeta("shared-item", "second.bin", "application/octet-stream", 4L)),
                )
            manager.handleOffer("peer-web", offer2) { false }
            manager.handleBinaryChunk("peer-web", "shared-item", "NOPE".encodeToByteArray())
            manager.respondToOffer(sessionId = offer2.sessionId, accept = true, busy = false, reason = null)
            manager.handleFileStart("peer-web", WebWireFileEvent(type = "FILE_START", sessionId = offer2.sessionId, itemId = "shared-item"))
            manager.handleBinaryChunk("peer-web", "shared-item", "GOOD".encodeToByteArray())
            manager.handleFileEnd("peer-web", WebWireFileEvent(type = "FILE_END", sessionId = offer2.sessionId, itemId = "shared-item"))
            runCurrent()

            assertTrue(target1.aborted)
            assertTrue(target2.committed)
            val savedBytes =
                target2.written
                    .flatMap { it.toList() }
                    .toByteArray()
                    .decodeToString()
            assertEquals("GOOD", savedBytes)

            // A stale chunk arriving after approval but before FILE_START fails closed
            val offer3 =
                WebWireOffer(
                    sessionId = "sess-3",
                    verificationCode = "9012",
                    senderName = "Web Peer",
                    senderOs = "WEB",
                    items = listOf(WebWireItemMeta("shared-item", "third.bin", "application/octet-stream", 4L)),
                )
            manager.handleOffer("peer-web", offer3) { false }
            manager.respondToOffer(sessionId = offer3.sessionId, accept = true, busy = false, reason = null)
            manager.handleBinaryChunk("peer-web", "shared-item", "PRE!".encodeToByteArray())
            runCurrent()

            val failed = receivedEvents.filterIsInstance<IncomingServerEvent.ReceiveFailed>().single()
            assertEquals("sess-3", failed.sessionId)
            assertTrue(failed.message.contains("Invalid transfer chunk"))
            collector.cancel()
        }

    private fun testIdentity(): LocalDeviceIdentity = LocalDeviceIdentity(id = "local-1", name = "Sendrift Test", os = DeviceOS.MACOS)

    private fun testRelayPeer(peerId: String): PeerDevice =
        PeerDevice(
            id = "ws:$peerId",
            name = "Web Peer",
            os = DeviceOS.WEB,
            host = "$WS_PEER_HOST_PREFIX$peerId",
            port = 0,
            isTrusted = false,
        )

    private class FakeRelayTransportLink : RelayTransportLink {
        private val lock = Mutex()
        val controlMessages = mutableListOf<Pair<String, JsonObject>>()
        val binaryFrames = mutableListOf<Pair<String, ByteArray>>()

        override suspend fun sendControl(
            targetPeerId: String,
            payload: JsonObject,
        ) {
            lock.withLock { controlMessages.add(targetPeerId to payload) }
        }

        override suspend fun sendBinary(
            targetPeerId: String,
            chunkFrame: ByteArray,
        ) {
            lock.withLock { binaryFrames.add(targetPeerId to chunkFrame) }
        }

        suspend fun awaitControlType(type: String) {
            awaitControlCount(type, 1)
        }

        suspend fun awaitControlCount(
            type: String,
            expected: Int,
        ) {
            while (lock.withLock { controlMessages.count { it.second["type"]?.jsonPrimitive?.content == type } } < expected) {
                delay(5L)
            }
        }

        suspend fun awaitBinaryCount(expected: Int) {
            while (lock.withLock { binaryFrames.size } < expected) {
                delay(5L)
            }
        }
    }

    private class FakeIncomingItemTarget : IncomingItemTarget {
        val written = mutableListOf<ByteArray>()
        var committed = false
        var aborted = false

        override suspend fun writeChunk(bytes: ByteArray) {
            written.add(bytes)
        }

        override suspend fun commit(): IncomingTargetResult {
            committed = true
            return IncomingTargetResult(savedUri = "file:///saved.bin", savedFileName = "saved.bin")
        }

        override suspend fun abort() {
            aborted = true
        }
    }

    private class FakePlatformTransferStorage(
        private val outgoingBytes: Map<String, ByteArray> = emptyMap(),
        private val incomingTargets: ArrayDeque<FakeIncomingItemTarget> = ArrayDeque(),
    ) : PlatformTransferStorage {
        override suspend fun openOutgoingReader(item: TransferItem): OutgoingItemReader {
            val data = outgoingBytes[item.id] ?: ByteArray(0)
            var offset = 0
            return object : OutgoingItemReader {
                override suspend fun readChunk(
                    buffer: ByteArray,
                    maxBytes: Int,
                ): Int {
                    if (offset >= data.size) return -1
                    val count = minOf(maxBytes, data.size - offset)
                    data.copyInto(buffer, destinationOffset = 0, startIndex = offset, endIndex = offset + count)
                    offset += count
                    return count
                }

                override suspend fun close() = Unit
            }
        }

        override suspend fun openIncomingTarget(item: TransferItem): IncomingItemTarget =
            incomingTargets.removeFirstOrNull() ?: FakeIncomingItemTarget()
    }
}
