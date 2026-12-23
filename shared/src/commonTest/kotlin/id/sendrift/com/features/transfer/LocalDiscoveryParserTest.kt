package id.sendrift.com.features.transfer

import id.sendrift.com.features.transfer.data.isSelfDiscoveredPeer
import id.sendrift.com.features.transfer.data.parseDiscoveredPeer
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.SENDRIFT_DEFAULT_PORT
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalDiscoveryParserTest {
    @Test
    fun `parses valid txt attributes into PeerDevice`() {
        val peer =
            parseDiscoveredPeer(
                serviceName = "Sendrift-Mac",
                host = "192.168.1.44",
                port = 54000,
                txtAttributes =
                    mapOf(
                        "id" to "peer-mac-1",
                        "name" to "Studio MacBook",
                        "os" to "macos",
                        "trusted" to "true",
                    ),
                fallbackOs = DeviceOS.ANDROID,
            )

        assertEquals("peer-mac-1", peer.id)
        assertEquals("Studio MacBook", peer.name)
        assertEquals(DeviceOS.MACOS, peer.os)
        assertEquals("192.168.1.44", peer.host)
        assertEquals(54000, peer.port)
        assertFalse(peer.isTrusted)
    }

    @Test
    fun `falls back cleanly when txt attributes are missing or invalid`() {
        val peer =
            parseDiscoveredPeer(
                serviceName = "Pixel-Service",
                host = "192.168.1.77",
                port = 0,
                txtAttributes = mapOf("os" to "unknown-os", "trusted" to "0"),
                fallbackOs = DeviceOS.IOS,
            )

        assertEquals("Pixel-Service", peer.id)
        assertEquals("Pixel-Service", peer.name)
        assertEquals(DeviceOS.IOS, peer.os)
        assertEquals(SENDRIFT_DEFAULT_PORT, peer.port)
        assertFalse(peer.isTrusted)
    }

    @Test
    fun `identifies self peer by matching local device id or registered service name`() {
        assertTrue(
            isSelfDiscoveredPeer(
                serviceName = "Sendrift-Other",
                txtAttributes = mapOf("id" to "local-uuid-123"),
                localDeviceId = "local-uuid-123",
                registeredServiceName = "Sendrift-local",
            ),
        )
        assertTrue(
            isSelfDiscoveredPeer(
                serviceName = "Sendrift-local",
                txtAttributes = emptyMap(),
                localDeviceId = "local-uuid-123",
                registeredServiceName = "Sendrift-local",
            ),
        )
        assertFalse(
            isSelfDiscoveredPeer(
                serviceName = "Sendrift-peer",
                txtAttributes = mapOf("id" to "remote-uuid-456"),
                localDeviceId = "local-uuid-123",
                registeredServiceName = "Sendrift-local",
            ),
        )
    }

    @Test
    fun rejectsMalformedDiscoveryMetadata() {
        val peer =
            parseDiscoveredPeer(
                serviceName = "Safe Service",
                host = "192.168.1.1",
                port = 70000,
                txtAttributes = mapOf("id" to "bad\u0000id", "name" to "x".repeat(100) + "\u0000", "port" to "65536", "trusted" to "true"),
            )
        assertEquals("Safe Service", peer.id)
        assertEquals(48, peer.name.length)
        assertEquals(SENDRIFT_DEFAULT_PORT, peer.port)
        assertFalse(peer.isTrusted)
    }
}
