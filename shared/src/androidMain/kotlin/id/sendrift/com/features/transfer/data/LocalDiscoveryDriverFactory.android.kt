package id.sendrift.com.features.transfer.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.UUID
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds

@Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
actual class LocalDiscoveryDriverFactory(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val activePort = AtomicInteger(SENDRIFT_DEFAULT_PORT)
    private val identity: LocalDeviceIdentity by lazy {
        LocalDeviceIdentity(
            id = loadOrCreateDeviceId(appContext),
            name = resolveLocalDeviceName(appContext),
            os = DeviceOS.ANDROID,
        )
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

    private companion object {
        const val PREFS_NAME = "sendrift_discovery_prefs"
        const val KEY_DEVICE_ID = "device_id"

        fun loadOrCreateDeviceId(context: Context): String {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val existing = prefs.getString(KEY_DEVICE_ID, null)?.takeIf { it.isNotBlank() }
            if (existing != null) return existing
            val generated = UUID.randomUUID().toString()
            prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
            return generated
        }

        fun resolveLocalDeviceName(context: Context): String {
            val configured =
                runCatching {
                    Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
                }.getOrNull()?.takeIf { it.isNotBlank() }
            return configured ?: Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android Device"
        }
    }
}

class AndroidNsdDiscoveryDriver(
    private val context: Context,
    private val identity: LocalDeviceIdentity? = null,
    private val listeningPortProvider: () -> Int = { SENDRIFT_DEFAULT_PORT },
) : LocalDiscoveryDriver {
    private var activeStopAction: (() -> Unit)? = null
    private val localIdentity: LocalDeviceIdentity by lazy {
        identity ?: LocalDeviceIdentity(
            id = loadOrCreateDeviceId(context),
            name = resolveLocalDeviceName(context),
            os = DeviceOS.ANDROID,
        )
    }

    override fun discoverPeers(): Flow<List<PeerDevice>> =
        callbackFlow {
            val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
            if (nsdManager == null) {
                close(IllegalStateException("NsdManager service unavailable on this device"))
                return@callbackFlow
            }

            val multicastLock = acquireMulticastLock()
            val peersLock = Any()
            val peersByServiceName = LinkedHashMap<String, PeerDevice>()
            val resolveQueue = Channel<NsdServiceInfo>(Channel.UNLIMITED)
            val serviceInfoCallbacks = mutableListOf<NsdManager.ServiceInfoCallback>()
            val registeredServiceName = AtomicReference<String?>(null)
            val restartSignal = Channel<Unit>(Channel.CONFLATED)

            fun emitSnapshot() {
                val snapshot = synchronized(peersLock) { peersByServiceName.values.toList() }
                trySend(snapshot)
            }

            fun recordResolved(
                serviceName: String,
                host: String,
                port: Int,
                attributes: Map<String, ByteArray>,
            ) {
                val txt = attributes.mapValues { (_, bytes) -> bytes.decodeToString() }
                if (
                    isSelfDiscoveredPeer(
                        serviceName = serviceName,
                        txtAttributes = txt,
                        localDeviceId = localIdentity.id,
                        registeredServiceName = registeredServiceName.get(),
                    )
                ) {
                    return
                }
                val peer =
                    parseDiscoveredPeer(
                        serviceName = serviceName,
                        host = host,
                        port = port,
                        txtAttributes = txt,
                        fallbackOs = DeviceOS.ANDROID,
                    )
                synchronized(peersLock) {
                    peersByServiceName[serviceName] = peer
                }
                emitSnapshot()
            }

            val resolverJob =
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    launch {
                        for (pending in resolveQueue) {
                            val resolved = resolveLegacyService(nsdManager, pending) ?: continue
                            val host = resolved.hostAddressCompat() ?: continue
                            recordResolved(
                                serviceName = resolved.serviceName,
                                host = host,
                                port = resolved.port,
                                attributes = resolved.attributes,
                            )
                        }
                    }
                } else {
                    null
                }

            val discoveryListener =
                object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(serviceType: String) {
                        emitSnapshot()
                    }

                    override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                        if (!serviceInfo.serviceType.contains("_sendrift._tcp", ignoreCase = true)) return
                        val localRegisteredName = registeredServiceName.get()
                        if (localRegisteredName != null && serviceInfo.serviceName == localRegisteredName) return

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            registerModernCallback(
                                nsdManager = nsdManager,
                                serviceInfo = serviceInfo,
                                callbacks = serviceInfoCallbacks,
                                lock = peersLock,
                                onResolved = { name, host, port, attrs ->
                                    recordResolved(name, host, port, attrs)
                                },
                                onLost = { name ->
                                    synchronized(peersLock) { peersByServiceName.remove(name) }
                                    emitSnapshot()
                                },
                            )
                        } else {
                            resolveQueue.trySend(serviceInfo)
                        }
                    }

                    override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                        synchronized(peersLock) {
                            peersByServiceName.remove(serviceInfo.serviceName)
                        }
                        emitSnapshot()
                    }

                    override fun onDiscoveryStopped(serviceType: String) = Unit

                    override fun onStartDiscoveryFailed(
                        serviceType: String,
                        errorCode: Int,
                    ) {
                        restartSignal.trySend(Unit)
                    }

                    override fun onStopDiscoveryFailed(
                        serviceType: String,
                        errorCode: Int,
                    ) = Unit
                }

            val registrationActive = AtomicBoolean(false)
            val registrationListener =
                object : NsdManager.RegistrationListener {
                    override fun onServiceRegistered(registeredInfo: NsdServiceInfo) {
                        val name = registeredInfo.serviceName
                        registeredServiceName.set(name)
                        val removed =
                            synchronized(peersLock) {
                                peersByServiceName.remove(name) != null
                            }
                        if (removed) {
                            emitSnapshot()
                        }
                    }

                    override fun onRegistrationFailed(
                        serviceInfo: NsdServiceInfo,
                        errorCode: Int,
                    ) {
                        registrationActive.set(false)
                    }

                    override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                        registrationActive.set(false)
                    }

                    override fun onUnregistrationFailed(
                        serviceInfo: NsdServiceInfo,
                        errorCode: Int,
                    ) {
                        registrationActive.set(false)
                    }
                }

            val discoveryActive = AtomicBoolean(false)

            fun startNsdSession() {
                if (!registrationActive.get()) {
                    try {
                        val advertisingInfo = buildAdvertisingServiceInfo()
                        registrationActive.set(true)
                        nsdManager.registerService(
                            advertisingInfo,
                            NsdManager.PROTOCOL_DNS_SD,
                            registrationListener,
                        )
                    } catch (_: Throwable) {
                        registrationActive.set(false)
                    }
                }

                if (discoveryActive.compareAndSet(false, true)) {
                    try {
                        nsdManager.discoverServices(
                            SENDRIFT_SERVICE_TYPE_ANDROID,
                            NsdManager.PROTOCOL_DNS_SD,
                            discoveryListener,
                        )
                    } catch (t: Throwable) {
                        discoveryActive.set(false)
                        close(t)
                    }
                }
            }

            fun stopNsdSession() {
                if (discoveryActive.compareAndSet(true, false)) {
                    runCatching { nsdManager.stopServiceDiscovery(discoveryListener) }
                }
                if (registrationActive.compareAndSet(true, false)) {
                    runCatching { nsdManager.unregisterService(registrationListener) }
                }
            }

            activeStopAction = { stopNsdSession() }
            startNsdSession()

            val connectivityManager =
                context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val networkCallback =
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        restartSignal.trySend(Unit)
                    }

                    override fun onLost(network: Network) {
                        synchronized(peersLock) { peersByServiceName.clear() }
                        emitSnapshot()
                    }
                }

            val hasNetworkStatePermission =
                context.checkSelfPermission(Manifest.permission.ACCESS_NETWORK_STATE) ==
                    PackageManager.PERMISSION_GRANTED
            val networkCallbackRegistered =
                if (hasNetworkStatePermission) {
                    runCatching {
                        val request =
                            NetworkRequest
                                .Builder()
                                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                                .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                                .build()
                        connectivityManager?.registerNetworkCallback(request, networkCallback)
                        true
                    }.getOrDefault(false)
                } else {
                    false
                }

            val restartJob =
                launch {
                    for (ignored in restartSignal) {
                        if (!isActive) break
                        delay(500.milliseconds)
                        stopNsdSession()
                        delay(200.milliseconds)
                        startNsdSession()
                    }
                }

            awaitClose {
                activeStopAction = null
                restartJob.cancel()
                restartSignal.close()
                if (networkCallbackRegistered) {
                    runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
                }
                resolverJob?.cancel()
                resolveQueue.close()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    synchronized(peersLock) {
                        for (cb in serviceInfoCallbacks) {
                            runCatching { nsdManager.unregisterServiceInfoCallback(cb) }
                        }
                        serviceInfoCallbacks.clear()
                    }
                }
                stopNsdSession()
                runCatching {
                    if (multicastLock?.isHeld == true) {
                        multicastLock.release()
                    }
                }
            }
        }

    override suspend fun stop() {
        activeStopAction?.invoke()
    }

    private fun acquireMulticastLock(): WifiManager.MulticastLock? =
        runCatching {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            wifi?.createMulticastLock("sendrift-mdns")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

    @Suppress("DEPRECATION")
    private suspend fun resolveLegacyService(
        nsdManager: NsdManager,
        serviceInfo: NsdServiceInfo,
    ): NsdServiceInfo? =
        suspendCancellableCoroutine { cont ->
            nsdManager.resolveService(
                serviceInfo,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(
                        serviceInfo: NsdServiceInfo,
                        errorCode: Int,
                    ) {
                        if (cont.isActive) cont.resume(null)
                    }

                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        if (cont.isActive) cont.resume(serviceInfo)
                    }
                },
            )
        }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun registerModernCallback(
        nsdManager: NsdManager,
        serviceInfo: NsdServiceInfo,
        callbacks: MutableList<NsdManager.ServiceInfoCallback>,
        lock: Any,
        onResolved: (String, String, Int, Map<String, ByteArray>) -> Unit,
        onLost: (String) -> Unit,
    ) {
        val directExecutor = Executor { runnable -> runnable.run() }
        val callback =
            object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit

                override fun onServiceUpdated(updatedInfo: NsdServiceInfo) {
                    val host = updatedInfo.hostAddresses.firstOrNull()?.hostAddress ?: return
                    onResolved(updatedInfo.serviceName, host, updatedInfo.port, updatedInfo.attributes)
                }

                override fun onServiceLost() {
                    onLost(serviceInfo.serviceName)
                }

                override fun onServiceInfoCallbackUnregistered() = Unit
            }
        synchronized(lock) {
            callbacks.add(callback)
        }
        nsdManager.registerServiceInfoCallback(serviceInfo, directExecutor, callback)
    }

    @Suppress("DEPRECATION")
    private fun NsdServiceInfo.hostAddressCompat(): String? = host?.hostAddress

    private fun buildAdvertisingServiceInfo(): NsdServiceInfo {
        val portValue = listeningPortProvider().takeIf { it > 0 } ?: SENDRIFT_DEFAULT_PORT
        return NsdServiceInfo().apply {
            serviceName = "Sendrift-${localIdentity.id.take(8)}"
            serviceType = SENDRIFT_SERVICE_TYPE_ANDROID
            port = portValue
            setAttribute("id", localIdentity.id)
            setAttribute("name", localIdentity.name)
            setAttribute("os", localIdentity.os.name)
            setAttribute("trusted", "false")
            setAttribute("port", portValue.toString())
            findLocalSiteIpv4()?.let { ip -> setAttribute("host", ip) }
        }
    }

    private fun findLocalSiteIpv4(): String? =
        runCatching {
            NetworkInterface
                .getNetworkInterfaces()
                ?.toList()
                ?.asSequence()
                ?.filter { it.isUp && !it.isLoopback }
                ?.flatMap { it.inetAddresses.toList().asSequence() }
                ?.filterIsInstance<Inet4Address>()
                ?.firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                ?.hostAddress
        }.getOrNull()

    private companion object {
        const val PREFS_NAME = "sendrift_discovery_prefs"
        const val KEY_DEVICE_ID = "device_id"

        fun loadOrCreateDeviceId(context: Context): String {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val existing = prefs.getString(KEY_DEVICE_ID, null)?.takeIf { it.isNotBlank() }
            if (existing != null) return existing
            val generated = UUID.randomUUID().toString()
            prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
            return generated
        }

        fun resolveLocalDeviceName(context: Context): String {
            val configured =
                runCatching {
                    Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
                }.getOrNull()?.takeIf { it.isNotBlank() }
            return configured ?: Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android Device"
        }
    }
}
