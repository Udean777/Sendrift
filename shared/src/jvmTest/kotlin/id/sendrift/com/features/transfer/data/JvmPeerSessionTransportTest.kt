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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class JvmPeerSessionTransportTest {
    @Test
    fun desktopReceivesTextLinksFilesAndMediaInOneOffer() =
        runTest {
            withPeers { sender, receiver ->
                val note = createTextTransferItem("note", "Catatan rapat 📎")
                val link = createTextTransferItem("link", "https://sendrift.id/docs")
                val bytes = byteArrayOf(0, 1, -1)
                val file = sender.item("file", "unknown.custom", bytes)
                val photo =
                    sender.item("photo", "photo.jpg", bytes).copy(
                        mimeType = "image/jpeg",
                        kind = TransferItemKind.MEDIA,
                    )
                val session = sender.session(receiver, note, link, file, photo)
                val completed = CompletableDeferred<IncomingServerEvent.ReceiveCompleted>()
                val collector =
                    launch(start = CoroutineStart.UNDISPATCHED) {
                        receiver.transport.observeIncomingEvents().collect { event ->
                            when (event) {
                                is IncomingServerEvent.OfferReceived ->
                                    receiver.transport.respondToOffer(event.session.sessionId, accept = true)

                                is IncomingServerEvent.ReceiveCompleted -> completed.complete(event)
                                else -> Unit
                            }
                        }
                    }

                val outgoing = sender.transport.sendOfferAndStream(session, "3141").toList()
                val outcome = outgoing.last()
                assertIs<OutgoingTransferEvent.Completed>(outcome, "Unexpected transfer outcome: $outcome")
                val savedItems = completed.await().savedItems
                assertEquals(session.items.map { it.kind }, savedItems.map { it.kind })
                assertEquals(note.textContent, savedItems[0].textContent)
                assertEquals(link.textContent, savedItems[1].textContent)
                assertContentEquals(bytes, Files.readAllBytes(receiver.downloads.resolve(file.fileName)))
                assertContentEquals(bytes, Files.readAllBytes(receiver.downloads.resolve(photo.fileName)))
                collector.cancelAndJoin()
            }
        }

    @Test
    fun transfersMultipleFilesBothWaysAndKeepsExistingFile() =
        runTest {
            withPeers { sender, receiver ->
                val payload = ByteArray(150_123) { (it % 227).toByte() }
                val first = sender.item("first", "photo.jpg", payload)
                val empty = sender.item("second", "empty.txt", byteArrayOf())
                Files.createDirectories(receiver.downloads)
                Files.writeString(receiver.downloads.resolve("photo.jpg"), "existing")

                val completed = CompletableDeferred<IncomingServerEvent.ReceiveCompleted>()
                val incoming = mutableListOf<IncomingServerEvent>()
                val collector =
                    launch(start = CoroutineStart.UNDISPATCHED) {
                        receiver.transport.observeIncomingEvents().collect { event ->
                            incoming.add(event)
                            when (event) {
                                is IncomingServerEvent.OfferReceived -> {
                                    assertEquals(sender.identity.id, event.session.peer.id)
                                    assertEquals(sender.port, event.session.peer.port)
                                    assertEquals("3141", event.verificationCode)
                                    receiver.transport.respondToOffer(event.session.sessionId, accept = true)
                                }

                                is IncomingServerEvent.ReceiveCompleted -> completed.complete(event)
                                else -> Unit
                            }
                        }
                    }
                val outgoing = sender.transport.sendOfferAndStream(sender.session(receiver, first, empty), "3141").toList()
                val received = completed.await()
                collector.cancelAndJoin()

                assertEquals(listOf("photo (1).jpg", "empty.txt"), received.savedItems.map { it.fileName })
                assertEquals("existing", Files.readString(receiver.downloads.resolve("photo.jpg")))
                assertContentEquals(payload, Files.readAllBytes(receiver.downloads.resolve("photo (1).jpg")))
                assertEquals(0L, Files.size(receiver.downloads.resolve("empty.txt")))
                assertTrue(incoming.any { it is IncomingServerEvent.ReceiveProgress })
                assertTrue(outgoing.any { it is OutgoingTransferEvent.Progress })
                assertIs<OutgoingTransferEvent.Completed>(outgoing.last())

                val reverse = receiver.item("reverse", "reply.bin", payload)
                val accept =
                    launch(start = CoroutineStart.UNDISPATCHED) {
                        sender.transport.observeIncomingEvents().collect { event ->
                            if (event is IncomingServerEvent.OfferReceived) {
                                sender.transport.respondToOffer(event.session.sessionId, accept = true)
                            }
                        }
                    }
                val reply = receiver.transport.sendOfferAndStream(receiver.session(sender, reverse), "2718").toList()
                assertIs<OutgoingTransferEvent.Completed>(reply.last())
                assertContentEquals(payload, Files.readAllBytes(sender.downloads.resolve("reply.bin")))
                accept.cancelAndJoin()
            }
        }

    @Test
    fun cancelsDuringStreamingAndRemovesPartialFile() =
        runTest {
            withPeers { sender, receiver ->
                val item = sender.item("large", "large.bin", ByteArray(512_000))
                val session = sender.session(receiver, item)
                val senderPaused = CompletableDeferred<Unit>()
                val releaseSender = CompletableDeferred<Unit>()
                val receiving = CompletableDeferred<Unit>()
                val cancelled = CompletableDeferred<IncomingServerEvent.RemoteCancelled>()
                val collector =
                    launch(start = CoroutineStart.UNDISPATCHED) {
                        receiver.transport.observeIncomingEvents().collect { event ->
                            when (event) {
                                is IncomingServerEvent.OfferReceived -> receiver.transport.respondToOffer(session.sessionId, accept = true)
                                is IncomingServerEvent.ReceiveProgress -> receiving.complete(Unit)
                                is IncomingServerEvent.RemoteCancelled -> cancelled.complete(event)
                                else -> Unit
                            }
                        }
                    }
                val outgoing =
                    async {
                        sender.transport
                            .sendOfferAndStream(session, "1234", chunkSizeBytes = 1_024)
                            .onEach {
                                if (it is OutgoingTransferEvent.Progress) {
                                    senderPaused.complete(Unit)
                                    releaseSender.await()
                                }
                            }.toList()
                    }
                senderPaused.await()
                receiving.await()
                sender.transport.cancelSession(session.sessionId, "Cancelled from test")
                assertEquals("Cancelled from test", cancelled.await().reason)
                outgoing.cancelAndJoin()
                collector.cancelAndJoin()
                assertFalse(Files.exists(receiver.downloads.resolve(item.fileName)))
                assertEquals(emptyList(), Files.list(receiver.downloads).use { it.toList() })
            }
        }

    @Test
    fun rejectsOfferAndTimesOutWithNoReceiverFiles() =
        runTest {
            withPeers { sender, receiver ->
                val item = sender.item("single", "single.txt", byteArrayOf(1))
                val decline =
                    launch(start = CoroutineStart.UNDISPATCHED) {
                        receiver.transport.observeIncomingEvents().collect { event ->
                            if (event is IncomingServerEvent.OfferReceived) {
                                receiver.transport.respondToOffer(event.session.sessionId, accept = false, reason = "No thanks")
                            }
                        }
                    }
                val declined = sender.transport.sendOfferAndStream(sender.session(receiver, item), "1234").toList()
                assertEquals(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Declined("No thanks")), declined.last())
                decline.cancelAndJoin()

                val timedOut =
                    sender.transport
                        .sendOfferAndStream(
                            sender.session(receiver, item),
                            "1234",
                            approvalTimeoutMs = 200L,
                        ).toList()
                assertEquals(OutgoingTransferEvent.Terminated(PeerOfferOutcome.TimedOut), timedOut.last())
                assertFalse(Files.exists(receiver.downloads))
            }
        }

    private suspend fun withPeers(block: suspend CoroutineScope.(Peer, Peer) -> Unit) {
        withContext(Dispatchers.IO) {
            withTimeout(15_000L) {
                val root = Files.createTempDirectory("sendrift-peers-")
                val sender = Peer(root.resolve("sender"), "sender")
                val receiver = Peer(root.resolve("receiver"), "receiver")
                try {
                    sender.port = sender.transport.startServer(0)
                    receiver.port = receiver.transport.startServer(sender.port)
                    assertTrue(sender.port > 0 && receiver.port > 0 && sender.port != receiver.port)
                    block(sender, receiver)
                } finally {
                    sender.transport.stopServer()
                    receiver.transport.stopServer()
                    root.toFile().deleteRecursively()
                }
            }
        }
    }

    private class Peer(
        private val root: Path,
        id: String,
    ) {
        val identity = LocalDeviceIdentity(id, id, DeviceOS.LINUX)
        val downloads: Path = root.resolve("downloads")
        val transport = JvmPeerSessionTransport(identity, downloads)
        var port = 0

        fun item(
            id: String,
            name: String,
            bytes: ByteArray,
        ): TransferItem {
            Files.createDirectories(root)
            val file = Files.write(root.resolve(name), bytes)
            return TransferItem(id, name, "application/octet-stream", bytes.size.toLong(), localUri = file.toUri().toString())
        }

        fun session(
            other: Peer,
            vararg items: TransferItem,
        ): TransferSession =
            TransferSession(
                sessionId =
                    java.util.UUID
                        .randomUUID()
                        .toString(),
                peer = PeerDevice(other.identity.id, other.identity.name, other.identity.os, "127.0.0.1", other.port),
                items = items.toList(),
                isIncoming = false,
            )
    }
}
