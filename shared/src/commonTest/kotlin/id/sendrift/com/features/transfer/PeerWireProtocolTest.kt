package id.sendrift.com.features.transfer

import id.sendrift.com.features.transfer.data.PeerWireProtocol
import id.sendrift.com.features.transfer.data.WireTransferOffer
import id.sendrift.com.features.transfer.data.generateVerificationCode
import id.sendrift.com.features.transfer.data.parseDiscoveredPeer
import id.sendrift.com.features.transfer.data.sanitizeReceivedFileName
import id.sendrift.com.features.transfer.data.toIncomingSession
import id.sendrift.com.features.transfer.data.toWireOffer
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.createTextTransferItem
import id.sendrift.com.features.transfer.domain.detectTextTransferKind
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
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
}
