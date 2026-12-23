package id.sendrift.com.features.transfer

import id.sendrift.com.features.transfer.data.PeerWireProtocol
import id.sendrift.com.features.transfer.data.WebRelayProtocol
import id.sendrift.com.features.transfer.data.WireTransferItem
import id.sendrift.com.features.transfer.data.WireTransferOffer
import id.sendrift.com.features.transfer.data.isValid
import id.sendrift.com.features.transfer.data.parseDiscoveredPeer
import id.sendrift.com.features.transfer.data.toIncomingSession
import id.sendrift.com.features.transfer.data.toWireOffer
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.createTextTransferItem
import id.sendrift.com.features.transfer.domain.detectTextTransferKind
import id.sendrift.com.features.transfer.domain.generateVerificationCode
import id.sendrift.com.features.transfer.domain.isSafeHttpLink
import id.sendrift.com.features.transfer.domain.sanitizeReceivedFileName
import id.sendrift.com.features.transfer.domain.sanitizeRelativePath
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PeerWireProtocolTest {
    @Test
    fun `encodes and decodes control offer frame`() {
        val peer = PeerDevice("p1", "Pixel 8a", DeviceOS.ANDROID, "192.168.1.20", 53317)
        val item = TransferItem("i1", "report.pdf", "application/pdf", 2048L)
        val session = TransferSession("sess-1", peer, listOf(item), isIncoming = false)

        val offer =
            session.toWireOffer(
                senderId = "sender-1",
                senderName = "iPhone 16",
                senderOs = DeviceOS.IOS,
                senderPort = 53317,
                verificationCode = "4821",
            )
        val frame =
            PeerWireProtocol.encodeControlFrame(
                PeerWireProtocol.TYPE_OFFER,
                PeerWireProtocol.encodeJson(offer),
            )

        val bodyLength = PeerWireProtocol.readIntBigEndian(frame, 0)
        assertEquals(frame.size - 4, bodyLength)
        assertEquals(PeerWireProtocol.TYPE_OFFER, frame[4])

        val decoded = PeerWireProtocol.decodeJson<WireTransferOffer>(frame.copyOfRange(5, frame.size))
        assertEquals("sess-1", decoded.sessionId)
        assertEquals("4821", decoded.verificationCode)
        assertEquals("report.pdf", decoded.items.single().fileName)

        val incoming = decoded.toIncomingSession("192.168.1.31")
        assertTrue(incoming.isIncoming)
        assertEquals("iPhone 16", incoming.peer.name)
        assertEquals("192.168.1.31", incoming.peer.host)
    }

    @Test
    fun `encodes and decodes binary chunk frame`() {
        val payload = byteArrayOf(10, 20, 30, 40, 50)
        val frame = PeerWireProtocol.encodeChunkFrame("item-42", payload, length = 3, startIndex = 1)

        assertEquals(PeerWireProtocol.TYPE_FILE_CHUNK, frame[4])
        val (itemId, bytes) = PeerWireProtocol.decodeChunkPayload(frame.copyOfRange(5, frame.size))
        assertEquals("item-42", itemId)
        assertContentEquals(byteArrayOf(20, 30, 40), bytes)
    }

    @Test
    fun `detects text vs link items and preserves kind across wire offer`() {
        assertEquals(TransferItemKind.LINK, detectTextTransferKind("https://sendrift.id/docs"))
        assertEquals(TransferItemKind.LINK, detectTextTransferKind("http://localhost:8080/api"))
        assertEquals(TransferItemKind.TEXT, detectTextTransferKind("hello world\nhttps://sendrift.id"))
        assertEquals(TransferItemKind.TEXT, detectTextTransferKind("Meeting at 15:00"))

        val linkItem = createTextTransferItem("txt-1", "  https://github.com/localsend  ")
        assertEquals(TransferItemKind.LINK, linkItem.kind)
        assertEquals("https://github.com/localsend", linkItem.textContent)
        assertEquals("Link (github.com)", linkItem.fileName)

        val peer = PeerDevice("p1", "Pixel 8a", DeviceOS.ANDROID, "192.168.1.20", 53317)
        val session = TransferSession("sess-link", peer, listOf(linkItem), isIncoming = false)
        val offer = session.toWireOffer("s1", "Mac", DeviceOS.MACOS, 53317, "1111")
        val decoded = PeerWireProtocol.decodeJson<WireTransferOffer>(PeerWireProtocol.encodeJson(offer).encodeToByteArray())
        val incoming = decoded.toIncomingSession("192.168.1.10")
        assertEquals(TransferItemKind.LINK, incoming.items.single().kind)
        assertEquals("Link (github.com)", incoming.items.single().fileName)
    }

    @Test
    fun `sanitizes unsafe incoming file names`() {
        assertEquals("secret.txt", sanitizeReceivedFileName("../../etc/secret.txt"))
        assertEquals("photo.jpg", sanitizeReceivedFileName("C:\\Users\\test\\photo.jpg"))
        assertEquals("sendrift_file", sanitizeReceivedFileName(".."))
        assertEquals("sendrift_file", sanitizeReceivedFileName("   "))
    }

    @Test
    fun `verification code is deterministic 4 digits and txt port fallback works`() {
        val code1 = generateVerificationCode("tx-peer-123")
        val code2 = generateVerificationCode("tx-peer-123")
        assertEquals(4, code1.length)
        assertEquals(code1, code2)

        val peer =
            parseDiscoveredPeer(
                serviceName = "Sendrift-abc",
                host = "192.168.1.50",
                port = 0,
                txtAttributes = mapOf("port" to "54321", "name" to "Galaxy S24"),
            )
        assertEquals(54321, peer.port)
        assertEquals("Galaxy S24", peer.name)
    }

    @Test
    fun rejectsMalformedOfferMetadataAndAggregateOverflow() {
        val item = WireTransferItem("item", "file.txt", "text/plain", 4L)
        val offer = WireTransferOffer("session", "peer", "Peer", DeviceOS.ANDROID, 53317, "1234", listOf(item))
        assertTrue(offer.isValid())
        assertFalse(offer.copy(sessionId = " ").isValid())
        assertFalse(offer.copy(senderPort = 65536).isValid())
        assertFalse(offer.copy(verificationCode = "not-code").isValid())
        assertFalse(offer.copy(items = listOf(item, item)).isValid())
        assertFalse(offer.copy(items = listOf(item.copy(sizeBytes = -1))).isValid())
        assertFalse(offer.copy(items = listOf(item.copy(id = "x".repeat(1025)))).isValid())
        assertFalse(offer.copy(items = listOf(item.copy(sizeBytes = Long.MAX_VALUE), item.copy(id = "other"))).isValid())
        assertFalse(offer.copy(items = listOf(item.copy(kind = TransferItemKind.LINK, sizeBytes = 256 * 1024L + 1))).isValid())
        assertFalse(offer.copy(items = listOf(item.copy(mimeType = "text/plain\r\n"))).isValid())
    }

    @Test
    fun rejectsUnsafeLinksAndReservedNames() {
        for (value in listOf("file:///tmp/note", "javascript:alert(1)", "sendrift://join", "https://user@host.test", "https://")) {
            assertFalse(isSafeHttpLink(value), value)
        }
        assertTrue(isSafeHttpLink("https://sendrift.pages.dev/app"))
        assertEquals("_CON.txt", sanitizeReceivedFileName("../CON.txt"))
        assertEquals("_NUL/file.txt", sanitizeRelativePath("../NUL/file.txt"))
    }

    @Test
    fun fuzzesMalformedBinaryFramingDeterministically() {
        val random = Random(0x12345678)
        repeat(512) { index ->
            val bytes = random.nextBytes(index % 64)
            WebRelayProtocol.decodeRelayEnvelope(bytes)
            WebRelayProtocol.decodeWebChunkFrame(bytes)
            WebRelayProtocol.decodeRelayBinaryChunk(bytes)
            runCatching { PeerWireProtocol.decodeChunkPayload(bytes) }.getOrNull()?.let { (_, chunk) ->
                assertTrue(chunk.isNotEmpty())
            }
        }
        assertFails { PeerWireProtocol.decodeChunkPayload(byteArrayOf(0, 0, 0, 1, -1, 1)) }
        assertFails { PeerWireProtocol.decodeChunkPayload(byteArrayOf(0, 0, 0, 1, 65)) }
        assertNull(WebRelayProtocol.decodeWebChunkFrame(byteArrayOf(0, 0, 0, 1, -1, 1)))
        assertNull(WebRelayProtocol.decodeRelayEnvelope(byteArrayOf(1, 1, -1, 1)))
    }
}
