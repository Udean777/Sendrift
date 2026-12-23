package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.PeerOfferOutcome
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.createTextTransferItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PeerWireSessionRunnerTest {
    private val senderIdentity = LocalDeviceIdentity("sender-1", "Pixel 9", DeviceOS.ANDROID)
    private val receiverIdentity = LocalDeviceIdentity("receiver-1", "iPhone 16", DeviceOS.IOS)
    private val receiverPeer = PeerDevice("receiver-1", "iPhone 16", DeviceOS.IOS, "10.0.0.2", 53317)

    @Test
    fun transfersMultiFileSessionAndCapturesTextPreview() =
        runTest {
            val binaryBytes = ByteArray(10_500) { (it % 251).toByte() }
            val textFileBytes = "hello from file\nline 2".encodeToByteArray()

            val senderStorage =
                InMemoryTransferStorage(
                    outgoingFiles =
                        mapOf(
                            "mem://bin" to binaryBytes,
                            "mem://notes" to textFileBytes,
                        ),
                )
            val receiverStorage = InMemoryTransferStorage()
            val (senderTransport, receiverTransport) = createPairedTransports()
            val senderRunner = PeerWireSessionRunner(senderIdentity, senderStorage, clockMs = { 1_000L })
            val receiverRunner = PeerWireSessionRunner(receiverIdentity, receiverStorage, clockMs = { 1_000L })

            val incomingEvents = mutableListOf<IncomingServerEvent>()
            val pendingDecisions = mutableMapOf<String, CompletableDeferred<WireOfferResponse>>()

            val receiverJob =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    receiverRunner.handleIncoming(
                        transport = receiverTransport,
                        approvalTimeoutMs = 5_000L,
                        isBusyOrStopping = { false },
                        onRegisterSession = { id, deferred ->
                            pendingDecisions[id] = deferred
                            true
                        },
                        onUnregisterSession = { id -> pendingDecisions.remove(id) },
                        emitEvent = { event ->
                            incomingEvents.add(event)
                            if (event is IncomingServerEvent.OfferReceived) {
                                pendingDecisions[event.session.sessionId]?.complete(
                                    WireOfferResponse(event.session.sessionId, PeerWireProtocol.DECISION_ACCEPTED),
                                )
                            }
                        },
                    )
                }

            val session =
                TransferSession(
                    sessionId = "tx-multi-1",
                    peer = receiverPeer,
                    items =
                        listOf(
                            TransferItem(
                                id = "item-1",
                                fileName = "archive.bin",
                                mimeType = "application/octet-stream",
                                sizeBytes = binaryBytes.size.toLong(),
                                localUri = "mem://bin",
                            ),
                            TransferItem(
                                id = "item-2",
                                fileName = "notes.txt",
                                mimeType = "text/plain",
                                sizeBytes = textFileBytes.size.toLong(),
                                localUri = "mem://notes",
                            ),
                        ),
                    isIncoming = false,
                )

            val outgoingEvents =
                senderRunner
                    .runOutgoing(
                        session = session,
                        verificationCode = "4242",
                        approvalTimeoutMs = 5_000L,
                        chunkSizeBytes = 2_048,
                        listeningPortProvider = { 53317 },
                        openTransport = { senderTransport },
                        onRegister = { _, _ -> },
                        onUnregister = { _, _ -> },
                    ).toList()

            receiverJob.join()

            val completed = assertIs<OutgoingTransferEvent.Completed>(outgoingEvents.last())
            assertEquals("hello from file\nline 2", completed.items[1].textContent)
            assertTrue(outgoingEvents.any { it is OutgoingTransferEvent.Progress })

            val receiveCompleted = incomingEvents.filterIsInstance<IncomingServerEvent.ReceiveCompleted>().single()
            assertEquals(2, receiveCompleted.savedItems.size)
            assertContentEquals(binaryBytes, receiverStorage.committedFiles["archive.bin"])
            assertContentEquals(textFileBytes, receiverStorage.committedFiles["notes.txt"])
            assertEquals("hello from file\nline 2", receiveCompleted.savedItems[1].textContent)
        }

    @Test
    fun handlesDeclinedBusyAndTimedOutOffers() =
        runTest {
            val item = TransferItem("i1", "doc.pdf", "application/pdf", 16L, localUri = "mem://doc")
            val senderStorage = InMemoryTransferStorage(outgoingFiles = mapOf("mem://doc" to ByteArray(16)))
            val senderRunner = PeerWireSessionRunner(senderIdentity, senderStorage, clockMs = { 1_000L })

            suspend fun runOutcome(
                decision: String?,
                reason: String? = null,
                busyOnReceiver: Boolean = false,
                timeoutMs: Long = 5_000L,
            ): PeerOfferOutcome {
                val (senderTransport, receiverTransport) = createPairedTransports()
                val receiverRunner = PeerWireSessionRunner(receiverIdentity, InMemoryTransferStorage(), clockMs = { 1_000L })
                val decisions = mutableMapOf<String, CompletableDeferred<WireOfferResponse>>()
                val receiverJob =
                    launch(start = CoroutineStart.UNDISPATCHED) {
                        receiverRunner.handleIncoming(
                            transport = receiverTransport,
                            approvalTimeoutMs = 5_000L,
                            isBusyOrStopping = { busyOnReceiver },
                            onRegisterSession = { id, deferred ->
                                decisions[id] = deferred
                                true
                            },
                            onUnregisterSession = { id -> decisions.remove(id) },
                            emitEvent = { event ->
                                if (event is IncomingServerEvent.OfferReceived && decision != null) {
                                    decisions[event.session.sessionId]?.complete(
                                        WireOfferResponse(event.session.sessionId, decision, reason),
                                    )
                                }
                            },
                        )
                    }
                val session = TransferSession("tx-$decision", receiverPeer, listOf(item), isIncoming = false)
                val events =
                    senderRunner
                        .runOutgoing(
                            session = session,
                            verificationCode = "1111",
                            approvalTimeoutMs = timeoutMs,
                            chunkSizeBytes = 1024,
                            listeningPortProvider = { 53317 },
                            openTransport = { senderTransport },
                            onRegister = { _, _ -> },
                            onUnregister = { _, _ -> },
                        ).toList()
                receiverJob.cancelAndJoin()
                return assertIs<OutgoingTransferEvent.Terminated>(events.last()).outcome
            }

            assertEquals(PeerOfferOutcome.Declined("No space"), runOutcome(PeerWireProtocol.DECISION_DECLINED, "No space"))
            assertIs<PeerOfferOutcome.Busy>(runOutcome(decision = null, busyOnReceiver = true))
            assertEquals(PeerOfferOutcome.TimedOut, runOutcome(decision = null, timeoutMs = 50L))
        }

    @Test
    fun transfersInlineTextAndLink() =
        runTest {
            val linkItem = createTextTransferItem("l1", "https://sendrift.id/docs")
            val noteItem = createTextTransferItem("t1", "Meeting notes for tomorrow")
            val session = TransferSession("tx-inline", receiverPeer, listOf(linkItem, noteItem), isIncoming = false)

            val (senderTransport, receiverTransport) = createPairedTransports()
            val senderRunner = PeerWireSessionRunner(senderIdentity, InMemoryTransferStorage(), clockMs = { 1_000L })
            val receiverRunner =
                PeerWireSessionRunner(
                    receiverIdentity,
                    InMemoryTransferStorage(),
                    clockMs = { 1_000L },
                )
            val decisions = mutableMapOf<String, CompletableDeferred<WireOfferResponse>>()
            val incomingEvents = mutableListOf<IncomingServerEvent>()

            val receiverJob =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    receiverRunner.handleIncoming(
                        transport = receiverTransport,
                        approvalTimeoutMs = 5_000L,
                        isBusyOrStopping = { false },
                        onRegisterSession = { id, deferred ->
                            decisions[id] = deferred
                            true
                        },
                        onUnregisterSession = { id -> decisions.remove(id) },
                        emitEvent = { event ->
                            incomingEvents.add(event)
                            if (event is IncomingServerEvent.OfferReceived) {
                                decisions[event.session.sessionId]?.complete(
                                    WireOfferResponse(event.session.sessionId, PeerWireProtocol.DECISION_ACCEPTED),
                                )
                            }
                        },
                    )
                }

            val outgoing =
                senderRunner
                    .runOutgoing(
                        session = session,
                        verificationCode = "8888",
                        approvalTimeoutMs = 5_000L,
                        chunkSizeBytes = 1024,
                        listeningPortProvider = { 53317 },
                        openTransport = { senderTransport },
                        onRegister = { _, _ -> },
                        onUnregister = { _, _ -> },
                    ).toList()
            receiverJob.join()

            assertIs<OutgoingTransferEvent.Completed>(outgoing.last())
            val received = incomingEvents.filterIsInstance<IncomingServerEvent.ReceiveCompleted>().single()
            assertEquals(TransferItemKind.LINK, received.savedItems[0].kind)
            assertEquals("https://sendrift.id/docs", received.savedItems[0].textContent)
            assertEquals(TransferItemKind.TEXT, received.savedItems[1].kind)
            assertEquals("Meeting notes for tomorrow", received.savedItems[1].textContent)
        }

    @Test
    fun cancelsMidStreamAndAbortsIncomingTarget() =
        runTest {
            val bigPayload = ByteArray(16_384) { 7 }
            val senderStorage = InMemoryTransferStorage(outgoingFiles = mapOf("mem://big" to bigPayload))
            val receiverStorage = InMemoryTransferStorage()
            val (senderTransport, receiverTransport) = createPairedTransports()

            val senderRunner =
                PeerWireSessionRunner(
                    senderIdentity,
                    senderStorage,
                    progressEmitIntervalChunks = 1,
                    clockMs = { 1_000L },
                )
            val receiverRunner =
                PeerWireSessionRunner(
                    receiverIdentity,
                    receiverStorage,
                    progressEmitIntervalChunks = 1,
                    clockMs = { 1_000L },
                )

            val decisions = mutableMapOf<String, CompletableDeferred<WireOfferResponse>>()
            val receiving = CompletableDeferred<Unit>()
            val remoteCancelled = CompletableDeferred<IncomingServerEvent.RemoteCancelled>()

            val receiverJob =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    receiverRunner.handleIncoming(
                        transport = receiverTransport,
                        approvalTimeoutMs = 5_000L,
                        isBusyOrStopping = { false },
                        onRegisterSession = { id, deferred ->
                            decisions[id] = deferred
                            true
                        },
                        onUnregisterSession = { id -> decisions.remove(id) },
                        emitEvent = { event ->
                            when (event) {
                                is IncomingServerEvent.OfferReceived ->
                                    decisions[event.session.sessionId]?.complete(
                                        WireOfferResponse(event.session.sessionId, PeerWireProtocol.DECISION_ACCEPTED),
                                    )

                                is IncomingServerEvent.ReceiveProgress -> receiving.complete(Unit)
                                is IncomingServerEvent.RemoteCancelled -> remoteCancelled.complete(event)
                                else -> Unit
                            }
                        },
                    )
                }

            val senderPaused = CompletableDeferred<Unit>()
            val releaseSender = CompletableDeferred<Unit>()
            val session =
                TransferSession(
                    sessionId = "tx-cancel",
                    peer = receiverPeer,
                    items =
                        listOf(
                            TransferItem(
                                id = "b1",
                                fileName = "big.bin",
                                mimeType = "application/octet-stream",
                                sizeBytes = bigPayload.size.toLong(),
                                localUri = "mem://big",
                            ),
                        ),
                    isIncoming = false,
                )

            val outgoingJob =
                async {
                    senderRunner
                        .runOutgoing(
                            session = session,
                            verificationCode = "7777",
                            approvalTimeoutMs = 5_000L,
                            chunkSizeBytes = 1024,
                            listeningPortProvider = { 53317 },
                            openTransport = { senderTransport },
                            onRegister = { _, _ -> },
                            onUnregister = { _, _ -> },
                        ).onEach {
                            if (it is OutgoingTransferEvent.Progress) {
                                senderPaused.complete(Unit)
                                releaseSender.await()
                            }
                        }.toList()
                }

            senderPaused.await()
            receiving.await()
            senderTransport.sendCancel("tx-cancel", "Cancelled mid-stream")
            senderTransport.close()
            assertEquals("Cancelled mid-stream", remoteCancelled.await().reason)
            outgoingJob.cancelAndJoin()
            receiverJob.join()

            assertTrue(receiverStorage.committedFiles.isEmpty())
            assertTrue(receiverStorage.abortedItems.contains("big.bin"))
        }

    @Test
    fun rejectsSenderApprovalBeforeLocalReceiverDecision() =
        runTest {
            val (senderTransport, receiverTransport) = createPairedTransports()
            val storage = InMemoryTransferStorage()
            val runner = PeerWireSessionRunner(receiverIdentity, storage, clockMs = { 1_000L })
            val events = mutableListOf<IncomingServerEvent>()
            val receiverJob =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    runner.handleIncoming(
                        transport = receiverTransport,
                        approvalTimeoutMs = 5_000L,
                        isBusyOrStopping = { false },
                        onRegisterSession = { _, _ -> true },
                        onUnregisterSession = {},
                        emitEvent = { events.add(it) },
                    )
                }
            val sessionId = "forged-approval"
            val offer =
                WireTransferOffer(
                    sessionId = sessionId,
                    senderId = senderIdentity.id,
                    senderName = senderIdentity.name,
                    senderOs = senderIdentity.os,
                    senderPort = 53317,
                    verificationCode = "1234",
                    items = listOf(WireTransferItem("item", "file.bin", "application/octet-stream", 4L, TransferItemKind.FILE)),
                )
            senderTransport.sendFrame(PeerWireSessionRunner.controlFrame(PeerWireProtocol.TYPE_OFFER, offer))
            senderTransport.sendFrame(
                PeerWireSessionRunner.controlFrame(
                    PeerWireProtocol.TYPE_RESPONSE,
                    WireOfferResponse(sessionId, PeerWireProtocol.DECISION_ACCEPTED),
                ),
            )

            receiverJob.join()
            assertTrue(events.any { it is IncomingServerEvent.OfferReceived })
            assertTrue(events.none { it is IncomingServerEvent.ReceiveStarted })
            assertTrue(events.none { it is IncomingServerEvent.ReceiveCompleted })
            val failure = events.filterIsInstance<IncomingServerEvent.ReceiveFailed>().single()
            assertTrue(failure.message.contains("Unexpected frame before approval"))
            assertTrue(storage.committedFiles.isEmpty())
        }

    @Test
    fun rejectsByteCountMismatchOnFileEnd() =
        runTest {
            val (senderTransport, receiverTransport) = createPairedTransports()
            val receiverStorage = InMemoryTransferStorage()
            val receiverRunner = PeerWireSessionRunner(receiverIdentity, receiverStorage, clockMs = { 1_000L })
            val decisions = mutableMapOf<String, CompletableDeferred<WireOfferResponse>>()
            val incomingEvents = mutableListOf<IncomingServerEvent>()

            val receiverJob =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    receiverRunner.handleIncoming(
                        transport = receiverTransport,
                        approvalTimeoutMs = 5_000L,
                        isBusyOrStopping = { false },
                        onRegisterSession = { id, deferred ->
                            decisions[id] = deferred
                            true
                        },
                        onUnregisterSession = { id -> decisions.remove(id) },
                        emitEvent = { event ->
                            incomingEvents.add(event)
                            if (event is IncomingServerEvent.OfferReceived) {
                                decisions[event.session.sessionId]?.complete(
                                    WireOfferResponse(event.session.sessionId, PeerWireProtocol.DECISION_ACCEPTED),
                                )
                            }
                        },
                    )
                }

            val item = TransferItem("i1", "mismatch.bin", "application/octet-stream", 100L)
            val offer =
                WireTransferOffer(
                    sessionId = "tx-mismatch",
                    senderId = senderIdentity.id,
                    senderName = senderIdentity.name,
                    senderOs = senderIdentity.os,
                    senderPort = 53317,
                    verificationCode = "9999",
                    items = listOf(WireTransferItem(item.id, item.fileName, item.mimeType, item.sizeBytes, item.kind)),
                )
            senderTransport.sendFrame(PeerWireSessionRunner.controlFrame(PeerWireProtocol.TYPE_OFFER, offer))
            val responseFrame = senderTransport.receiveFrame()!!
            assertEquals(PeerWireProtocol.TYPE_RESPONSE, responseFrame.type)

            senderTransport.sendFrame(
                PeerWireSessionRunner.controlFrame(
                    PeerWireProtocol.TYPE_FILE_START,
                    WireFileStart("tx-mismatch", item.id, item.fileName, item.mimeType, 100L, item.kind),
                ),
            )
            senderTransport.sendFrame(PeerWireProtocol.encodeChunkFrame(item.id, ByteArray(40)))
            senderTransport.sendFrame(
                PeerWireSessionRunner.controlFrame(
                    PeerWireProtocol.TYPE_FILE_END,
                    WireFileEnd("tx-mismatch", item.id),
                ),
            )

            receiverJob.join()
            val failed = incomingEvents.filterIsInstance<IncomingServerEvent.ReceiveFailed>().single()
            assertTrue(failed.message.contains("expected bytes", ignoreCase = true))
            assertTrue(receiverStorage.committedFiles.isEmpty())
            assertTrue(receiverStorage.abortedItems.contains("mismatch.bin"))
        }

    private fun createPairedTransports(): Pair<InMemoryPeerFrameTransport, InMemoryPeerFrameTransport> {
        val aToB = Channel<PeerFrame>(Channel.BUFFERED)
        val bToA = Channel<PeerFrame>(Channel.BUFFERED)
        return InMemoryPeerFrameTransport(outgoing = aToB, incoming = bToA, host = "10.0.0.2") to
            InMemoryPeerFrameTransport(outgoing = bToA, incoming = aToB, host = "10.0.0.1")
    }

    private class InMemoryPeerFrameTransport(
        private val outgoing: Channel<PeerFrame>,
        private val incoming: Channel<PeerFrame>,
        private val host: String,
    ) : PeerFrameTransport {
        override suspend fun sendFrame(frameBytes: ByteArray) {
            val type = frameBytes[4]
            val payload = frameBytes.copyOfRange(5, frameBytes.size)
            outgoing.send(PeerFrame(type, payload))
        }

        override suspend fun receiveFrame(): PeerFrame? = incoming.receiveCatching().getOrNull()

        override suspend fun sendCancel(
            sessionId: String,
            reason: String?,
        ) {
            val ignoredCancelResult =
                runCatching {
                    sendFrame(
                        PeerWireSessionRunner.controlFrame(
                            PeerWireProtocol.TYPE_CANCEL,
                            WireSessionCancel(sessionId, reason),
                        ),
                    )
                }
        }

        override fun remoteHost(): String = host

        override suspend fun close() {
            outgoing.close()
        }
    }

    private class InMemoryTransferStorage(
        private val outgoingFiles: Map<String, ByteArray> = emptyMap(),
    ) : PlatformTransferStorage {
        val committedFiles = mutableMapOf<String, ByteArray>()
        val abortedItems = mutableListOf<String>()

        override suspend fun openOutgoingReader(item: TransferItem): OutgoingItemReader {
            val data = outgoingFiles[item.localUri] ?: error("Missing mock file ${item.localUri}")
            var offset = 0
            return object : OutgoingItemReader {
                override suspend fun readChunk(
                    buffer: ByteArray,
                    maxBytes: Int,
                ): Int {
                    if (offset >= data.size) return -1
                    val toRead = min(maxBytes, data.size - offset)
                    data.copyInto(buffer, destinationOffset = 0, startIndex = offset, endIndex = offset + toRead)
                    offset += toRead
                    return toRead
                }

                override suspend fun close() = Unit
            }
        }

        override suspend fun openIncomingTarget(item: TransferItem): IncomingItemTarget {
            val chunks = mutableListOf<ByteArray>()
            return object : IncomingItemTarget {
                override suspend fun writeChunk(bytes: ByteArray) {
                    chunks.add(bytes.copyOf())
                }

                override suspend fun commit(): IncomingTargetResult {
                    val total = chunks.sumOf { it.size }
                    val merged = ByteArray(total)
                    var pos = 0
                    for (chunk in chunks) {
                        chunk.copyInto(merged, destinationOffset = pos)
                        pos += chunk.size
                    }
                    committedFiles[item.fileName] = merged
                    return IncomingTargetResult(savedUri = "mem://saved/${item.fileName}", savedFileName = item.fileName)
                }

                override suspend fun abort() {
                    abortedItems.add(item.fileName)
                }
            }
        }
    }
}
