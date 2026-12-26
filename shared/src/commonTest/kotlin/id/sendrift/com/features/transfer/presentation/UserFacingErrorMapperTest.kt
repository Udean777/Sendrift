package id.sendrift.com.features.transfer.presentation

import id.sendrift.com.features.transfer.data.sync.SendriftApiException
import id.sendrift.com.features.transfer.domain.DiscoveryPermissionDeniedException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UserFacingErrorMapperTest {
    @Test
    fun `discoveryError maps permission, wifi, unavailable, and unknown errors without leaking details`() {
        val permission = UserFacingErrorMapper.discoveryError(DiscoveryPermissionDeniedException("Local network denied (-65555)"))
        assertTrue(permission.isPermissionDenied)
        assertEquals("Allow local network access so Sendrift can find nearby devices.", permission.userMessage)
        assertFalse(permission.userMessage.contains("-65555"))

        val noWifi = UserFacingErrorMapper.discoveryError(IllegalStateException("No multicast-capable IPv4 interface is available"))
        assertFalse(noWifi.isPermissionDenied)
        assertEquals("Connect to Wi-Fi so Sendrift can find nearby devices.", noWifi.userMessage)

        val unavailable = UserFacingErrorMapper.discoveryError(IllegalStateException("NsdManager service unavailable on this device"))
        assertFalse(unavailable.isPermissionDenied)
        assertEquals("Nearby device search isn’t available on this device right now.", unavailable.userMessage)

        val unknown = UserFacingErrorMapper.discoveryError(RuntimeException("java.lang.IllegalStateException: secret_host_123"))
        assertFalse(unknown.isPermissionDenied)
        assertEquals("Couldn’t search for nearby devices. Check your connection and try again.", unknown.userMessage)
        assertFalse(unknown.userMessage.contains("secret_host_123"))
    }

    @Test
    fun `receiveSetupError maps permission, busy port, and generic errors`() {
        assertEquals(
            "Allow local network access so this device can receive transfers.",
            UserFacingErrorMapper.receiveSetupError(DiscoveryPermissionDeniedException("denied")),
        )
        assertEquals(
            "Another copy of Sendrift may already be open. Close it and try again.",
            UserFacingErrorMapper.receiveSetupError(IllegalStateException("Address already in use: bind")),
        )
        assertEquals(
            "Couldn’t get this device ready to receive transfers.",
            UserFacingErrorMapper.receiveSetupError(RuntimeException("NWListener failed code 99")),
        )
    }

    @Test
    fun `remote peer messages never echo untrusted reason strings`() {
        val declined = UserFacingErrorMapper.peerDeclinedMessage("Pixel 9")
        assertEquals("Pixel 9 declined the transfer.", declined)

        val busy = UserFacingErrorMapper.peerBusyMessage("Pixel 9")
        assertEquals("Pixel 9 is busy with another transfer.", busy)

        assertEquals(
            "Pixel 9 disconnected before the transfer finished.",
            UserFacingErrorMapper.remoteCancelledMessage("Pixel 9", "Connection lost on socket 42"),
        )
        assertEquals(
            "The transfer request from Pixel 9 expired.",
            UserFacingErrorMapper.remoteCancelledMessage("Pixel 9", "Timed out waiting for recipient"),
        )
        assertEquals(
            "Pixel 9 cancelled the transfer.",
            UserFacingErrorMapper.remoteCancelledMessage("Pixel 9", "SQLITE_CONSTRAINT secret-server-msg"),
        )
    }

    @Test
    fun `transferError maps every category without leaking raw system or protocol text`() {
        assertEquals(
            "The transfer stopped because the app went into the background. Keep Sendrift open and try again.",
            UserFacingErrorMapper.transferError("Android stopped the background transfer"),
        )
        assertEquals(
            "Not enough storage space on this device to save the files.",
            UserFacingErrorMapper.transferError("write failed: ENOSPC (No space left on device)", isIncoming = true),
        )
        assertEquals(
            "Couldn’t save the incoming files on this device. Check your storage and try again.",
            UserFacingErrorMapper.transferError("Unable to create MediaStore download for photo.jpg", isIncoming = true),
        )
        assertEquals(
            "Couldn’t read one of the selected files. Make sure it’s still on your device and try again.",
            UserFacingErrorMapper.transferError("photo.jpg changed during transfer", isIncoming = false),
        )
        assertEquals(
            "The transfer timed out. Make sure both devices stay awake and connected, then try again.",
            UserFacingErrorMapper.transferError("Transfer stalled waiting for recipient acknowledgement"),
        )
        assertEquals(
            "This transfer reached the connection limit. Try sending fewer or smaller files, or connect on the same Wi-Fi.",
            UserFacingErrorMapper.transferError("Private relay message limit reached"),
        )
        assertEquals(
            "Couldn’t reach that device from your browser. Try connecting through a private room.",
            UserFacingErrorMapper.transferError("Direct LAN sockets are unavailable in browser"),
        )
        assertEquals(
            "Connection lost during the transfer. Check your network and try again.",
            UserFacingErrorMapper.transferError("Web signaling connection unavailable"),
        )
        assertEquals(
            "Sendrift doesn’t have permission to complete this transfer. Check your device settings and try again.",
            UserFacingErrorMapper.transferError("Access denied by OS"),
        )
        assertEquals(
            "Something went wrong while transferring the files. Start a new transfer to try again.",
            UserFacingErrorMapper.transferError("Unexpected frame before approval: CHUNK"),
        )

        val unknownIncoming =
            UserFacingErrorMapper.transferError(
                rawReason = null,
                isIncoming = true,
                error = NullPointerException("secret_internal_path"),
            )
        assertEquals("Couldn’t finish receiving the transfer. Ask the sender to try again.", unknownIncoming)
        assertFalse(unknownIncoming.contains("secret_internal_path"))

        val unknownOutgoing =
            UserFacingErrorMapper.transferError(
                rawReason = "java.lang.RuntimeException: boom",
                isIncoming = false,
            )
        assertEquals("The transfer couldn’t be completed. Try sending again.", unknownOutgoing)
    }

    @Test
    fun `transferError and updateCheckError are idempotent for already mapped safe messages`() {
        val discoveryMsg = UserFacingErrorMapper.discoveryError(IllegalStateException("wifi off")).userMessage
        assertEquals(discoveryMsg, UserFacingErrorMapper.transferError(discoveryMsg))

        val transferMsg = UserFacingErrorMapper.transferError("File transfer timed out", isIncoming = true)
        assertEquals(transferMsg, UserFacingErrorMapper.transferError(transferMsg))

        val safeUpdateMsg = "The update server couldn’t be reached right now. Try again later."
        assertEquals(safeUpdateMsg, UserFacingErrorMapper.updateCheckError(safeUpdateMsg))

        val unsafeUpdateMsg = UserFacingErrorMapper.updateCheckError("GitHub returned HTTP 503: stacktrace")
        assertEquals("Couldn’t check for updates right now.", unsafeUpdateMsg)
        assertFalse(unsafeUpdateMsg.contains("503"))
    }

    @Test
    fun `syncError maps API statuses and network failures without leaking HTTP codes`() {
        assertEquals(
            "You don’t have permission to sync history right now.",
            UserFacingErrorMapper.syncError(SendriftApiException(401, "Unauthorized")),
        )
        assertEquals(
            "Too many sync requests. Please wait a moment and try again.",
            UserFacingErrorMapper.syncError(SendriftApiException(429, "Rate limit")),
        )
        assertEquals(
            "History sync is temporarily unavailable. Try again later.",
            UserFacingErrorMapper.syncError(SendriftApiException(500, "Sync push failed (HTTP 500)")),
        )
        assertEquals(
            "Couldn’t sync your history right now. Try again later.",
            UserFacingErrorMapper.syncError(SendriftApiException(400, "Bad request")),
        )
        assertEquals(
            "You appear to be offline. Your history will sync when you’re back online.",
            UserFacingErrorMapper.syncError(IllegalStateException("Offline")),
        )
        assertEquals(
            "Couldn’t sync your history right now. Try again later.",
            UserFacingErrorMapper.syncError(RuntimeException("internal sql error")),
        )
    }

    @Test
    fun `filePickerError maps permission, missing file, and unknown errors`() {
        assertEquals(
            "Sendrift doesn’t have permission to read the selected files.",
            UserFacingErrorMapper.filePickerError(SecurityException("Permission Denial")),
        )
        assertEquals(
            "One of the selected files couldn’t be found.",
            UserFacingErrorMapper.filePickerError(IllegalStateException("No such file or directory")),
        )
        assertEquals(
            "Couldn’t read the selected files. Try picking them again.",
            UserFacingErrorMapper.filePickerError(IllegalArgumentException("Unsupported URI scheme")),
        )
    }
}
