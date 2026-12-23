package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.presentation.displayLabel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebRelayProtocolTest {
    @Test
    fun `encodeRelayEnvelope and decodeRelayEnvelope round-trip payload`() {
        val payload = byteArrayOf(1, 2, 3, 42, -1)
        val encoded = WebRelayProtocol.encodeRelayEnvelope("peer-web-123", payload)
        val decoded = WebRelayProtocol.decodeRelayEnvelope(encoded)

        assertNotNull(decoded)
        assertEquals("peer-web-123", decoded.first)
        assertEquals(payload.toList(), decoded.second.toList())
        assertNull(WebRelayProtocol.decodeRelayEnvelope(byteArrayOf(0x02, 0x01, 0x41)))
    }

    @Test
    fun `encodeWebChunkFrame and decodeWebChunkFrame round-trip chunk`() {
        val chunk = "Hello Sendrift Web".encodeToByteArray()
        val frame = WebRelayProtocol.encodeWebChunkFrame("item-42", chunk)
        val decoded = WebRelayProtocol.decodeWebChunkFrame(frame)

        assertNotNull(decoded)
        assertEquals("item-42", decoded.first)
        assertEquals(chunk.decodeToString(), decoded.second.decodeToString())
    }

    @Test
    fun `decodeRelayBinaryChunk round-trips 64 KB chunk in a single pass`() {
        val payload = ByteArray(RELAY_CHUNK_SIZE_BYTES) { (it and 0xFF).toByte() }
        val chunkFrame = WebRelayProtocol.encodeWebChunkFrame("item-64k", payload)
        val envelope = WebRelayProtocol.encodeRelayEnvelope("peer-web-64k", chunkFrame)
        val decoded = WebRelayProtocol.decodeRelayBinaryChunk(envelope)

        assertNotNull(decoded)
        assertEquals("peer-web-64k", decoded.first)
        assertEquals("item-64k", decoded.second)
        assertEquals(RELAY_CHUNK_SIZE_BYTES, decoded.third.size)
        assertEquals(payload.first(), decoded.third.first())
        assertEquals(payload.last(), decoded.third.last())
        assertNull(WebRelayProtocol.decodeRelayBinaryChunk(byteArrayOf(0x02, 0x01, 0x41)))
    }

    @Test
    fun `WebWireProgressAck and ackFlowControl serialize and deserialize cleanly`() {
        val ack = WebWireProgressAck(sessionId = "s-1", itemId = "item-1", bytesReceived = RELAY_FLOW_ACK_INTERVAL_BYTES)
        val encodedAck = WebRelayProtocol.json.encodeToString(WebWireProgressAck.serializer(), ack)
        val decodedAck = WebRelayProtocol.json.decodeFromString(WebWireProgressAck.serializer(), encodedAck)
        assertEquals(ack, decodedAck)

        val response = WebWireResponse(sessionId = "s-1", decision = "ACCEPTED", ackFlowControl = true)
        val encodedResp = WebRelayProtocol.json.encodeToString(WebWireResponse.serializer(), response)
        val decodedResp = WebRelayProtocol.json.decodeFromString(WebWireResponse.serializer(), encodedResp)
        assertTrue(decodedResp.ackFlowControl)

        val legacyResp =
            WebRelayProtocol.json.decodeFromString(
                WebWireResponse.serializer(),
                """{"type":"RESPONSE","sessionId":"s-1","decision":"ACCEPTED"}""",
            )
        assertEquals(false, legacyResp.ackFlowControl)
    }

    @Test
    fun `DeviceOS WEB formats cleanly`() {
        assertEquals("Web", DeviceOS.WEB.displayLabel())
        val webPeer = WsPeerSummaryDto(peerId = "abc", name = "Chrome Browser", os = "WEB").toPeerDevice()
        assertEquals(DeviceOS.WEB, webPeer.os)
        assertTrue(webPeer.isRelay)
        assertEquals("abc", WebRelayProtocol.extractRelayPeerId(webPeer.host))
        assertEquals(
            WebRelayProtocol.json.encodeToString(PeerDevice.serializer(), webPeer.copy(isRelay = false)),
            WebRelayProtocol.json.encodeToString(PeerDevice.serializer(), webPeer),
        )
    }

    @Test
    fun roomSelectionNormalizesCodesAndExistingInvitationLinks() {
        val token = "A".repeat(43)
        val invite = "SD2.00000000-0000-0000-0000-000000000001.$token.$token"

        assertEquals("AB12CD", WebRelayProtocol.normalizeRoomCode(" ab12cd "))
        assertEquals(invite, WebRelayProtocol.normalizeRoomCode(invite))
        assertEquals(invite, WebRelayProtocol.normalizeRoomCode(" https://custom.example/app#invite=$invite "))
        assertEquals(invite, WebRelayProtocol.normalizeRoomCode("#invite=$invite"))
        assertEquals(invite, WebRelayProtocol.normalizeRoomCode("sendrift://join#invite=$invite"))
        assertNull(WebRelayProtocol.normalizeRoomCode(" "))
        assertNull(WebRelayProtocol.normalizeRoomCode("invalid"))
        assertNull(WebRelayProtocol.normalizeRoomCode("https://custom.example/other#invite=$invite"))
    }

    @Test
    fun `mergeDiscoveredPeers keeps LAN peers and avoids duplicating same native device`() {
        val lan =
            listOf(
                PeerDevice(id = "lan-1", name = "Pixel 9", os = DeviceOS.ANDROID, host = "192.168.1.5", port = 53317),
            )
        val relay =
            listOf(
                PeerDevice(id = "ws:r1", name = "Pixel 9", os = DeviceOS.ANDROID, host = "ws-peer:r1", port = 0),
                PeerDevice(id = "ws:w1", name = "Chrome Browser", os = DeviceOS.WEB, host = "ws-peer:w1", port = 0),
                PeerDevice(id = "ws:i1", name = "iPhone 16", os = DeviceOS.IOS, host = "ws-peer:i1", port = 0),
            )
        val merged = mergeDiscoveredPeers(lan, relay)
        assertEquals(listOf("lan-1", "ws:w1", "ws:i1"), merged.map { it.id })
    }

    @Test
    fun `CompositeDiscoveryDriver continues emitting LAN peers when relay driver fails`() =
        runTest {
            val lanDriver =
                object : LocalDiscoveryDriver {
                    override fun discoverPeers(): Flow<List<PeerDevice>> =
                        flowOf(
                            listOf(
                                PeerDevice(
                                    id = "lan-mac",
                                    name = "MacBook Air",
                                    os = DeviceOS.MACOS,
                                    host = "192.168.1.20",
                                    port = 53317,
                                ),
                            ),
                        )

                    override suspend fun stop() = Unit
                }
            val failingRelayDriver =
                object : LocalDiscoveryDriver {
                    override fun discoverPeers(): Flow<List<PeerDevice>> =
                        flow {
                            throw IllegalStateException("Offline")
                        }

                    override suspend fun stop() = Unit
                }

            val composite = CompositeDiscoveryDriver(lanDriver, failingRelayDriver)
            val peers = composite.discoverPeers().first()
            assertEquals(1, peers.size)
            assertEquals("lan-mac", peers.first().id)
        }
}
