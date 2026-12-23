package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow

@Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
actual class LocalDiscoveryDriverFactory(
    private val localIdentityProvider: () -> LocalDeviceIdentity = {
        LocalDeviceIdentity(
            id = "web-peer",
            name = "Web Browser",
            os = DeviceOS.WEB,
        )
    },
) {
    private val deviceNameOverride = MutableStateFlow<String?>(null)

    actual fun create(): LocalDiscoveryDriver =
        NoOpWebLocalDiscoveryDriver(
            onUpdateDeviceName = { name ->
                deviceNameOverride.value = name
            },
        )

    actual fun createPeerSessionTransport(): PeerSessionTransport = WebRtcPeerSessionTransport()

    internal actual fun localIdentity(): LocalDeviceIdentity {
        val base = localIdentityProvider()
        val override = deviceNameOverride.value?.takeIf { it.isNotBlank() } ?: return base
        return base.copy(name = override)
    }

    internal actual fun createTransferStorage(): PlatformTransferStorage = WebIncomingStorage()
}

private class NoOpWebLocalDiscoveryDriver(
    private val onUpdateDeviceName: (String) -> Unit,
) : LocalDiscoveryDriver {
    override fun discoverPeers(): Flow<List<PeerDevice>> = emptyFlow()

    override suspend fun stop() = Unit

    override fun updateLocalDeviceName(name: String) {
        onUpdateDeviceName(name)
    }
}
