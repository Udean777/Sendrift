package id.sendrift.com.features.transfer.data

import android.content.Context
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.SENDRIFT_DEFAULT_PORT
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.atomic.AtomicInteger

@Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
actual class LocalDiscoveryDriverFactory(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val activePort = AtomicInteger(SENDRIFT_DEFAULT_PORT)
    private val identityState: MutableStateFlow<LocalDeviceIdentity> by lazy {
        MutableStateFlow(loadOrCreateAndroidDeviceIdentity(appContext))
    }

    actual fun create(): LocalDiscoveryDriver =
        AndroidNsdDiscoveryDriver(
            context = appContext,
            identity = identityState.value,
            listeningPortProvider = { activePort.get() },
            identityProvider = { identityState.value },
            onUpdateDeviceName = { name ->
                identityState.value = identityState.value.copy(name = name)
            },
        )

    actual fun createPeerSessionTransport(): PeerSessionTransport =
        AndroidPeerSessionTransport(
            context = appContext,
            identity = identityState.value,
            activePort = activePort,
            identityProvider = { identityState.value },
        )

    internal actual fun localIdentity(): LocalDeviceIdentity = identityState.value

    internal actual fun createTransferStorage(): PlatformTransferStorage = AndroidIncomingStorage(appContext)
}
