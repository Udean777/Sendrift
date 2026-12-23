package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import kotlinx.coroutines.flow.Flow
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
    actual fun create(): LocalDiscoveryDriver = NoOpWebLocalDiscoveryDriver()

    actual fun createPeerSessionTransport(): PeerSessionTransport = WebRtcPeerSessionTransport()

    internal actual fun localIdentity(): LocalDeviceIdentity = localIdentityProvider()

    internal actual fun createTransferStorage(): PlatformTransferStorage = WebIncomingStorage()
}

private class NoOpWebLocalDiscoveryDriver : LocalDiscoveryDriver {
    override fun discoverPeers(): Flow<List<PeerDevice>> = emptyFlow()

    override suspend fun stop() = Unit
}
