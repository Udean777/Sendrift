package id.sendrift.com.features.transfer.data

import android.content.Context
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import java.util.concurrent.atomic.AtomicInteger

@Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
actual class LocalDiscoveryDriverFactory(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val activePort = AtomicInteger(SENDRIFT_DEFAULT_PORT)
    private val identity: LocalDeviceIdentity by lazy {
        loadOrCreateAndroidDeviceIdentity(appContext)
    }

    actual fun create(): LocalDiscoveryDriver =
        AndroidNsdDiscoveryDriver(
            context = appContext,
            identity = identity,
            listeningPortProvider = { activePort.get() },
        )

    actual fun createPeerSessionTransport(): PeerSessionTransport =
        AndroidPeerSessionTransport(
            context = appContext,
            identity = identity,
            activePort = activePort,
        )

    internal actual fun localIdentity(): LocalDeviceIdentity = identity

    internal actual fun createTransferStorage(): PlatformTransferStorage = AndroidIncomingStorage(appContext)
}
