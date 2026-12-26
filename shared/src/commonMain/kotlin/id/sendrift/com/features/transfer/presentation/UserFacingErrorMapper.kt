package id.sendrift.com.features.transfer.presentation

import id.sendrift.com.features.transfer.data.sync.SendriftApiException
import id.sendrift.com.features.transfer.domain.DiscoveryPermissionDeniedException

data class DiscoveryErrorMapping(
    val isPermissionDenied: Boolean,
    val userMessage: String,
)

object UserFacingErrorMapper {
    private const val DISCOVERY_PERMISSION_DENIED =
        "Allow local network access so Sendrift can find nearby devices."
    private const val DISCOVERY_NO_WIFI =
        "Connect to Wi-Fi so Sendrift can find nearby devices."
    private const val DISCOVERY_UNAVAILABLE =
        "Nearby device search isn’t available on this device right now."
    private const val DISCOVERY_GENERIC =
        "Couldn’t search for nearby devices. Check your connection and try again."

    private const val RECEIVE_SETUP_PERMISSION =
        "Allow local network access so this device can receive transfers."
    private const val RECEIVE_SETUP_PORT_BUSY =
        "Another copy of Sendrift may already be open. Close it and try again."
    private const val RECEIVE_SETUP_GENERIC =
        "Couldn’t get this device ready to receive transfers."

    private const val NOTIFY_PEER_GENERIC =
        "Couldn’t reach the other device."
    private const val ACCEPT_TRANSFER_GENERIC =
        "Couldn’t accept the transfer. Ask the sender to try again."

    private const val TRANSFER_BACKGROUND =
        "The transfer stopped because the app went into the background. Keep Sendrift open and try again."
    private const val TRANSFER_NO_SPACE =
        "Not enough storage space on this device to save the files."
    private const val TRANSFER_SAVE_FAILED =
        "Couldn’t save the incoming files on this device. Check your storage and try again."
    private const val TRANSFER_READ_FAILED =
        "Couldn’t read one of the selected files. Make sure it’s still on your device and try again."
    private const val TRANSFER_TIMEOUT =
        "The transfer timed out. Make sure both devices stay awake and connected, then try again."
    private const val TRANSFER_LIMIT =
        "This transfer reached the connection limit. Try sending fewer or smaller files, or connect on the same Wi-Fi."
    private const val TRANSFER_BROWSER_DIRECT =
        "Couldn’t reach that device from your browser. Try connecting through a private room."
    private const val TRANSFER_CONNECTION_LOST =
        "Connection lost during the transfer. Check your network and try again."
    private const val TRANSFER_PERMISSION =
        "Sendrift doesn’t have permission to complete this transfer. Check your device settings and try again."
    private const val TRANSFER_PROTOCOL_ERROR =
        "Something went wrong while transferring the files. Start a new transfer to try again."
    private const val TRANSFER_INCOMING_GENERIC =
        "Couldn’t finish receiving the transfer. Ask the sender to try again."
    private const val TRANSFER_OUTGOING_GENERIC =
        "The transfer couldn’t be completed. Try sending again."

    private const val SYNC_PERMISSION =
        "You don’t have permission to sync history right now."
    private const val SYNC_RATE_LIMITED =
        "Too many sync requests. Please wait a moment and try again."
    private const val SYNC_UNAVAILABLE =
        "History sync is temporarily unavailable. Try again later."
    private const val SYNC_OFFLINE =
        "You appear to be offline. Your history will sync when you’re back online."
    private const val SYNC_GENERIC =
        "Couldn’t sync your history right now. Try again later."

    private const val FILE_PICKER_PERMISSION =
        "Sendrift doesn’t have permission to read the selected files."
    private const val FILE_PICKER_MISSING =
        "One of the selected files couldn’t be found."
    private const val FILE_PICKER_GENERIC =
        "Couldn’t read the selected files. Try picking them again."

    private const val UPDATE_UNKNOWN_VERSION =
        "Couldn’t read the installed app version."
    private const val UPDATE_CHECK_GENERIC =
        "Couldn’t check for updates right now."
    private const val UPDATE_SERVER_UNREACHABLE =
        "The update server couldn’t be reached right now. Try again later."
    private const val UPDATE_DETAILS_UNREADABLE =
        "Couldn’t read the update details right now."
    private const val UPDATE_VERSION_UNREADABLE =
        "Couldn’t read the latest version number."

    private val SAFE_TRANSFER_AND_DISCOVERY_MESSAGES =
        setOf(
            DISCOVERY_PERMISSION_DENIED,
            DISCOVERY_NO_WIFI,
            DISCOVERY_UNAVAILABLE,
            DISCOVERY_GENERIC,
            RECEIVE_SETUP_PERMISSION,
            RECEIVE_SETUP_PORT_BUSY,
            RECEIVE_SETUP_GENERIC,
            NOTIFY_PEER_GENERIC,
            ACCEPT_TRANSFER_GENERIC,
            TRANSFER_BACKGROUND,
            TRANSFER_NO_SPACE,
            TRANSFER_SAVE_FAILED,
            TRANSFER_READ_FAILED,
            TRANSFER_TIMEOUT,
            TRANSFER_LIMIT,
            TRANSFER_BROWSER_DIRECT,
            TRANSFER_CONNECTION_LOST,
            TRANSFER_PERMISSION,
            TRANSFER_PROTOCOL_ERROR,
            TRANSFER_INCOMING_GENERIC,
            TRANSFER_OUTGOING_GENERIC,
        )

    private val SAFE_UPDATE_MESSAGES =
        setOf(
            UPDATE_UNKNOWN_VERSION,
            UPDATE_CHECK_GENERIC,
            UPDATE_SERVER_UNREACHABLE,
            UPDATE_DETAILS_UNREADABLE,
            UPDATE_VERSION_UNREADABLE,
        )

    fun discoveryError(error: Throwable): DiscoveryErrorMapping {
        val text = error.message.orEmpty().lowercase()
        return when {
            error is DiscoveryPermissionDeniedException ||
                text.containsAny("permission", "denied", "not authorized", "access denied") ->
                DiscoveryErrorMapping(isPermissionDenied = true, userMessage = DISCOVERY_PERMISSION_DENIED)

            text.containsAny("multicast", "interface", "no route", "network is unreachable", "wifi", "wi-fi", "offline", "not connected") ->
                DiscoveryErrorMapping(isPermissionDenied = false, userMessage = DISCOVERY_NO_WIFI)

            text.containsAny("unavailable", "not supported", "unsupported") ->
                DiscoveryErrorMapping(isPermissionDenied = false, userMessage = DISCOVERY_UNAVAILABLE)

            else -> DiscoveryErrorMapping(isPermissionDenied = false, userMessage = DISCOVERY_GENERIC)
        }
    }

    fun receiveSetupError(error: Throwable): String {
        val text = error.message.orEmpty().lowercase()
        return when {
            error is DiscoveryPermissionDeniedException || text.containsAny("permission", "denied") ->
                RECEIVE_SETUP_PERMISSION

            text.containsAny("address already in use", "bind", "port") ->
                RECEIVE_SETUP_PORT_BUSY

            else -> RECEIVE_SETUP_GENERIC
        }
    }

    fun notifyPeerError(): String = NOTIFY_PEER_GENERIC

    fun acceptTransferError(): String = ACCEPT_TRANSFER_GENERIC

    fun peerDeclinedMessage(peerName: String): String = "$peerName declined the transfer."

    fun peerBusyMessage(peerName: String): String = "$peerName is busy with another transfer."

    fun remoteCancelledMessage(
        peerName: String,
        rawReason: String?,
    ): String {
        val text = rawReason.orEmpty().lowercase()
        return when {
            text.containsAny("disconnect", "connection lost", "closed") ->
                "$peerName disconnected before the transfer finished."

            text.containsAny("timed out", "timeout", "expired") ->
                "The transfer request from $peerName expired."

            else -> "$peerName cancelled the transfer."
        }
    }

    fun transferError(
        rawReason: String?,
        isIncoming: Boolean = false,
        error: Throwable? = null,
    ): String {
        if (error == null && rawReason != null && rawReason in SAFE_TRANSFER_AND_DISCOVERY_MESSAGES) {
            return rawReason
        }
        val text =
            buildString {
                error?.message?.let {
                    append(it.lowercase())
                    append(' ')
                }
                rawReason?.let { append(it.lowercase()) }
            }
        return when {
            text.containsAny("background") -> TRANSFER_BACKGROUND

            text.containsAny("no space", "enospc", "storage full", "disk full") -> TRANSFER_NO_SPACE

            text.containsAny(
                "changed during transfer",
                "missing file",
                "cannot read",
                "cannot open",
                "unable to read",
                "unable to open",
                "unable to write",
                "unable to save",
                "couldn’t save",
                "couldn't save",
                "couldn’t finish saving",
                "couldn't finish saving",
                "couldn’t read",
                "couldn't read",
                "mediastore",
                "filereader",
                "documents directory",
            ) -> if (isIncoming) TRANSFER_SAVE_FAILED else TRANSFER_READ_FAILED

            text.containsAny("timed out", "timeout", "stalled", "did not acknowledge", "did not confirm") ->
                TRANSFER_TIMEOUT

            text.containsAny("limit", "too large", "too big", "too many", "exceeds") ->
                TRANSFER_LIMIT

            text.containsAny("browser", "direct lan", "can’t be reached directly", "can't be reached directly") ->
                TRANSFER_BROWSER_DIRECT

            text.containsAny(
                "socket",
                "disconnect",
                "connection",
                "closed",
                "refused",
                "reset",
                "broken pipe",
                "eof",
                "unreachable",
                "offline",
                "network",
                "signaling",
                "relay",
                "room",
                "couldn’t reach",
                "couldn't reach",
                "could not connect",
            ) -> TRANSFER_CONNECTION_LOST

            error is DiscoveryPermissionDeniedException ||
                text.containsAny("permission", "denied", "unauthorized", "forbidden") ->
                TRANSFER_PERMISSION

            text.containsAny(
                "frame",
                "handshake",
                "offer",
                "metadata",
                "chunk",
                "expected bytes",
                "mismatch",
                "invalid",
                "unexpected",
                "corrupt",
                "sequence",
                "payload",
                "encrypted",
            ) -> TRANSFER_PROTOCOL_ERROR

            else -> if (isIncoming) TRANSFER_INCOMING_GENERIC else TRANSFER_OUTGOING_GENERIC
        }
    }

    fun syncError(error: Throwable): String {
        if (error is SendriftApiException) {
            return when {
                error.statusCode == 401 || error.statusCode == 403 -> SYNC_PERMISSION
                error.statusCode == 429 -> SYNC_RATE_LIMITED
                error.statusCode >= 500 -> SYNC_UNAVAILABLE
                else -> SYNC_GENERIC
            }
        }
        val text = error.message.orEmpty().lowercase()
        return if (text.containsAny("offline", "network", "connect", "unresolved", "timeout", "timed out", "host", "socket")) {
            SYNC_OFFLINE
        } else {
            SYNC_GENERIC
        }
    }

    fun filePickerError(error: Throwable): String {
        val text = error.message.orEmpty().lowercase()
        return when {
            text.containsAny("permission", "denied", "security") -> FILE_PICKER_PERMISSION
            text.containsAny("not found", "no such file", "missing") -> FILE_PICKER_MISSING
            else -> FILE_PICKER_GENERIC
        }
    }

    fun updateCheckError(rawReason: String?): String =
        if (rawReason != null && rawReason in SAFE_UPDATE_MESSAGES) {
            rawReason
        } else {
            UPDATE_CHECK_GENERIC
        }

    private fun String.containsAny(vararg needles: String): Boolean = needles.any { contains(it) }
}
