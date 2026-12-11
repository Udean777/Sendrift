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

    fun switchRoom(code: String?)
}
