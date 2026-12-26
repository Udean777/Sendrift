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
import android.util.Log
import androidx.annotation.RequiresApi
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.SENDRIFT_DEFAULT_PORT
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds

private const val TAG = "AndroidNsdDiscovery"

class AndroidNsdDiscoveryDriver(
    private val context: Context,
    private val identity: LocalDeviceIdentity? = null,
    private val listeningPortProvider: () -> Int = { SENDRIFT_DEFAULT_PORT },
    private val identityProvider: (() -> LocalDeviceIdentity)? = null,
    private val onUpdateDeviceName: (String) -> Unit = {},
) : LocalDiscoveryDriver {
    private var activeStopAction: (() -> Unit)? = null
    private val initialIdentity: LocalDeviceIdentity by lazy {
        identity ?: loadOrCreateAndroidDeviceIdentity(context)
    }

    private fun currentIdentity(): LocalDeviceIdentity = identityProvider?.invoke() ?: initialIdentity

    override fun updateLocalDeviceName(name: String) {
        onUpdateDeviceName(name)
    }

    override fun discoverPeers(): Flow<List<PeerDevice>> =
        callbackFlow {
            val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
            if (nsdManager == null) {
                close(IllegalStateException("Nearby device search isn’t available on this device."))
                return@callbackFlow
            }

            val multicastLock = acquireMulticastLock()
            val restartSignal = Channel<Unit>(Channel.CONFLATED)
            val session =
                NsdSessionController(
                    nsdManager = nsdManager,
                    localIdentity = currentIdentity(),
                    listeningPortProvider = listeningPortProvider,
                    scope = this,
                    onPeersChanged = { snapshot -> trySend(snapshot) },
                    onRestartRequested = { restartSignal.trySend(Unit) },
                    onFatalError = { error -> close(error) },
                )

            activeStopAction = { session.stopSession() }
            session.startSession()

            val networkMonitor =
                NetworkRestartMonitor(
                    context = context,
                    onNetworkAvailable = { restartSignal.trySend(Unit) },
                    onNetworkLost = { session.clearPeers() },
                )
            networkMonitor.register()

            val restartJob =
                launch {
                    while (isActive) {
                        restartSignal.receiveCatching().getOrNull() ?: break
                        delay(500.milliseconds)
                        session.stopSession()
                        delay(200.milliseconds)
                        session.startSession()
                    }
                }

            awaitClose {
                activeStopAction = null
                restartJob.cancel()
                restartSignal.close()
                networkMonitor.unregister()
                session.close()
                val ignoredReleaseResult =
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
}

private class NsdSessionController(
    private val nsdManager: NsdManager,
    private val localIdentity: LocalDeviceIdentity,
    private val listeningPortProvider: () -> Int,
    scope: CoroutineScope,
    private val onPeersChanged: (List<PeerDevice>) -> Unit,
    private val onRestartRequested: () -> Unit,
    private val onFatalError: (Throwable) -> Unit,
) {
    private fun currentIdentity(): LocalDeviceIdentity = localIdentity

    private val peersLock = Any()
    private val peersByServiceName = LinkedHashMap<String, PeerDevice>()
    private val resolveQueue = Channel<NsdServiceInfo>(Channel.UNLIMITED)
    private val serviceInfoCallbacks = mutableListOf<NsdManager.ServiceInfoCallback>()
    private val registeredServiceName = AtomicReference<String?>(null)
    private val registrationActive = AtomicBoolean(false)
    private val discoveryActive = AtomicBoolean(false)

    private val resolverJob: Job? =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            scope.launch {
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

    private val discoveryListener =
        object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {
                emitSnapshot()
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!serviceInfo.serviceType.contains("_sendrift._tcp", ignoreCase = true)) return
                val localRegisteredName = registeredServiceName.get()
                if (localRegisteredName != null && serviceInfo.serviceName == localRegisteredName) return

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    registerModernCallback(serviceInfo)
                } else {
                    resolveQueue.trySend(serviceInfo)
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                removePeer(serviceInfo.serviceName)
            }

            override fun onDiscoveryStopped(serviceType: String) = Unit

            override fun onStartDiscoveryFailed(
                serviceType: String,
                errorCode: Int,
            ) {
                onRestartRequested()
            }

            override fun onStopDiscoveryFailed(
                serviceType: String,
                errorCode: Int,
            ) = Unit
        }

    private val registrationListener =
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

    fun startSession() {
        if (!registrationActive.get()) {
            try {
                val advertisingInfo = buildAdvertisingServiceInfo()
                registrationActive.set(true)
                nsdManager.registerService(
                    advertisingInfo,
                    NsdManager.PROTOCOL_DNS_SD,
                    registrationListener,
                )
            } catch (failure: RuntimeException) {
                registrationActive.set(false)
                Log.w(TAG, "Failed to register NSD service", failure)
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
                onFatalError(t)
            }
        }
    }

    fun stopSession() {
        if (discoveryActive.compareAndSet(true, false)) {
            val ignoredStopResult = runCatching { nsdManager.stopServiceDiscovery(discoveryListener) }
        }
        if (registrationActive.compareAndSet(true, false)) {
            val ignoredUnregisterResult = runCatching { nsdManager.unregisterService(registrationListener) }
        }
    }

    fun clearPeers() {
        synchronized(peersLock) { peersByServiceName.clear() }
        emitSnapshot()
    }

    fun close() {
        resolverJob?.cancel()
        resolveQueue.close()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            synchronized(peersLock) {
                for (cb in serviceInfoCallbacks) {
                    val ignoredUnregisterResult = runCatching { nsdManager.unregisterServiceInfoCallback(cb) }
                }
                serviceInfoCallbacks.clear()
            }
        }
        stopSession()
    }

    private fun emitSnapshot() {
        val snapshot = synchronized(peersLock) { peersByServiceName.values.toList() }
        onPeersChanged(snapshot)
    }

    private fun removePeer(serviceName: String) {
        synchronized(peersLock) {
            peersByServiceName.remove(serviceName)
        }
        emitSnapshot()
    }

    private fun recordResolved(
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
                localDeviceId = currentIdentity().id,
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
    private fun registerModernCallback(serviceInfo: NsdServiceInfo) {
        val directExecutor = Executor { runnable -> runnable.run() }
        val callback =
            object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit

                override fun onServiceUpdated(updatedInfo: NsdServiceInfo) {
                    val host = updatedInfo.hostAddresses.firstOrNull()?.hostAddress ?: return
                    recordResolved(
                        serviceName = updatedInfo.serviceName,
                        host = host,
                        port = updatedInfo.port,
                        attributes = updatedInfo.attributes,
                    )
                }

                override fun onServiceLost() {
                    removePeer(serviceInfo.serviceName)
                }

                override fun onServiceInfoCallbackUnregistered() = Unit
            }
        synchronized(peersLock) {
            serviceInfoCallbacks.add(callback)
        }
        nsdManager.registerServiceInfoCallback(serviceInfo, directExecutor, callback)
    }

    @Suppress("DEPRECATION")
    private fun NsdServiceInfo.hostAddressCompat(): String? = host?.hostAddress

    private fun buildAdvertisingServiceInfo(): NsdServiceInfo {
        val portValue = listeningPortProvider().takeIf { it > 0 } ?: SENDRIFT_DEFAULT_PORT
        val activeIdentity = currentIdentity()
        return NsdServiceInfo().apply {
            serviceName = "Sendrift-${activeIdentity.id.take(8)}"
            serviceType = SENDRIFT_SERVICE_TYPE_ANDROID
            port = portValue
            setAttribute("id", activeIdentity.id)
            setAttribute("name", activeIdentity.name)
            setAttribute("os", activeIdentity.os.name)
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
}

private class NetworkRestartMonitor(
    private val context: Context,
    private val onNetworkAvailable: () -> Unit,
    private val onNetworkLost: () -> Unit,
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private var registered = false

    private val networkCallback =
        object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                onNetworkAvailable()
            }

            override fun onLost(network: Network) {
                onNetworkLost()
            }
        }

    fun register() {
        val hasNetworkStatePermission =
            context.checkSelfPermission(Manifest.permission.ACCESS_NETWORK_STATE) ==
                PackageManager.PERMISSION_GRANTED
        if (!hasNetworkStatePermission) return
        registered =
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
    }

    fun unregister() {
        if (registered) {
            val ignoredUnregisterResult = runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
            registered = false
        }
    }
}
