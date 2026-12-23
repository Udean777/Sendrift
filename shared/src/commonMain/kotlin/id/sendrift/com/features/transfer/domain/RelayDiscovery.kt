package id.sendrift.com.features.transfer.domain

import kotlinx.coroutines.flow.StateFlow

enum class RelayConnectionStatus {
    UNAVAILABLE,
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    INVITATION_UNAVAILABLE,
    ROOM_CODE_UNAVAILABLE,
}

data class RelayInvitation(
    val hostCode: String,
    val guestCode: String,
    val expiresAtMs: Long?,
)

interface RelayDiscovery {
    val connectionStatus: StateFlow<RelayConnectionStatus>
    val privateRelayEnabled: StateFlow<Boolean>? get() = null

    /** Returns the canonical room selection, or null when the input is invalid. */
    fun normalizeRoomCode(rawCode: String): String?

    fun switchRoom(code: String?)

    suspend fun createPrivateInvite(): RelayInvitation? = null
}
