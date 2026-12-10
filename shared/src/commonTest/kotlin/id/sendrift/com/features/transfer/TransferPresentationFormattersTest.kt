package id.sendrift.com.features.transfer

import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.DockSatelliteInfo
import id.sendrift.com.features.transfer.presentation.formatDiscoveryStatusLabel
import id.sendrift.com.features.transfer.presentation.formatSidebarDiscoveryLabel
import id.sendrift.com.features.transfer.presentation.isActiveTransferSession
import id.sendrift.com.features.transfer.presentation.toDockSatelliteInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TransferPresentationFormattersTest {
    private val samplePeer =
        PeerDevice(
            id = "peer-1",
            name = "Pixel 9",
            host = "192.168.1.10",
            port = 52891,
            os = DeviceOS.ANDROID,
        )

    @Test
    fun dockSatelliteResolvesProgressAndApprovalStates() {
        assertNull(TransferState.Idle.toDockSatelliteInfo())
        assertFalse(TransferState.Idle.isActiveTransferSession())

        val transferring =
            TransferState.Transferring(
                session =
                    TransferSession(
                        sessionId = "s-1",
                        peer = samplePeer,
                        items =
                            listOf(
                                TransferItem(
                                    id = "i-1",
                                    fileName = "photo.jpg",
                                    mimeType = "image/jpeg",
                                    sizeBytes = 200L,
                                    bytesTransferred = 50L,
                                ),
                            ),
                        isIncoming = true,
                    ),
                throughputBytesPerSecond = 1_000L,
            )
        assertEquals(DockSatelliteInfo(isIncoming = true, label = "25%"), transferring.toDockSatelliteInfo())
        assertTrue(transferring.isActiveTransferSession())

        val awaiting =
            TransferState.AwaitingApproval(
                session = transferring.session,
                verificationCode = "1234",
                expiresAtMs = 1_000L,
            )
        assertEquals(DockSatelliteInfo(isIncoming = true, label = "Review"), awaiting.toDockSatelliteInfo())
        assertTrue(awaiting.isActiveTransferSession())
    }

    @Test
    fun discoveryStatusLabelsFormatPausedAndLiveStates() {
        assertEquals("Paused", formatDiscoveryStatusLabel(isAutoDiscoveryPaused = true, peerCount = 3))
        assertEquals("Live · 3 nearby", formatDiscoveryStatusLabel(isAutoDiscoveryPaused = false, peerCount = 3))
        assertEquals("Paused", formatSidebarDiscoveryLabel(isAutoDiscoveryPaused = true, isDiscovering = true))
        assertEquals("Discovering", formatSidebarDiscoveryLabel(isAutoDiscoveryPaused = false, isDiscovering = true))
        assertEquals("Idle", formatSidebarDiscoveryLabel(isAutoDiscoveryPaused = false, isDiscovering = false))
    }
}
