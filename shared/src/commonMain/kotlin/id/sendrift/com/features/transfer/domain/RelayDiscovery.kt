package id.sendrift.com.features.transfer.domain

import kotlinx.coroutines.flow.StateFlow

enum class RelayConnectionStatus {
    UNAVAILABLE,
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
}

interface RelayDiscovery {
    val connectionStatus: StateFlow<RelayConnectionStatus>
    val privateRelayEnabled: StateFlow<Boolean>? get() = null

    fun switchRoom(code: String?)

    suspend fun createPrivateInvite(): Pair<String, String>? = null
}
