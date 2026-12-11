package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.createTextTransferItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class JvmPrivateRelayTransportTest {
    @Test
    fun transfersMixedItemsThroughLocalCloudflareWorker() =
        runTest {
            val url = System.getenv("SENDRIFT_TEST_LOCAL_WORKER")
            assumeTrue(url != null && url.matches(Regex("ws://127\\.0\\.0\\.1:[0-9]+/ws")))
            val endpoint = requireNotNull(url)
            withContext(Dispatchers.IO) {
                withTimeout(20_000) {
                    val root = Files.createTempDirectory("sendrift-private-tests")
                    val downloads = root.resolve("guest")
                    val guest =
                        WebRelayBridge(
                            endpoint,
                            LocalDeviceIdentity("test-guest", "Guest", DeviceOS.MACOS),
                            JvmIncomingStorage(downloads),
                            this,
                        )
                    val host =
                        WebRelayBridge(
                            endpoint,
                            LocalDeviceIdentity("test-host", "Host", DeviceOS.MACOS),
                            JvmIncomingStorage(root.resolve("host")),
                            this,
                        )
                    try {
                        val (hostInvite, guestInvite) = host.createPrivateInvite()
                        host.switchRoom(hostInvite)
                        guest.switchRoom(guestInvite)
                        val receiver = guest.sessionTransport()
                        receiver.startServer(0)
                        val peer =
                            host
                                .discoveryDriver()
                                .discoverPeers()
                                .first { it.size == 1 }
                                .single()
                        val note = createTextTransferItem("note", "Sendrift 📎")
                        val link = createTextTransferItem("link", "https://example.com/docs")
                        val bytes = byteArrayOf(0, 1, -1)
                        val source = Files.write(root.resolve("sample.custom"), bytes)
                        val file =
                            TransferItem("file", "sample.custom", "application/octet-stream", 3, localUri = source.toUri().toString())
                        val completed = CompletableDeferred<IncomingServerEvent.ReceiveCompleted>()
                        val collector =
                            launch(start = CoroutineStart.UNDISPATCHED) {
                                receiver.observeIncomingEvents().collect { event ->
                                    when (event) {
                                        is IncomingServerEvent.OfferReceived -> {
                                            assertNull(
                                                event.session.items
                                                    .first()
                                                    .textContent,
                                            )
                                            receiver.respondToOffer(event.session.sessionId, accept = true)
                                        }

                                        is IncomingServerEvent.ReceiveCompleted -> completed.complete(event)
                                        else -> Unit
                                    }
                                }
                            }
                        val outgoing =
                            host
                                .sessionTransport()
                                .sendOfferAndStream(TransferSession("session", peer, listOf(note, link, file), isIncoming = false), "1234")
                                .toList()
                        assertIs<OutgoingTransferEvent.Completed>(outgoing.last(), outgoing.last().toString())
                        val received = completed.await().savedItems
                        assertEquals(note.textContent, received[0].textContent)
                        assertEquals(link.textContent, received[1].textContent)
                        assertContentEquals(bytes, Files.readAllBytes(downloads.resolve(file.fileName)))
                        collector.cancelAndJoin()
                    } finally {
                        host.close()
                        guest.close()
                        root.toFile().deleteRecursively()
                    }
                }
            }
        }
}
