package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.atomic.AtomicReference
import javax.jmdns.JmDNS
import javax.jmdns.ServiceEvent
import javax.jmdns.ServiceInfo
import javax.jmdns.ServiceListener

internal class JvmLocalDiscoveryDriver(
    private val identity: LocalDeviceIdentity,
    private val transport: JvmPeerSessionTransport,
    private val identityProvider: () -> LocalDeviceIdentity = { identity },
    private val onUpdateDeviceName: (String) -> Unit = {},
) : LocalDiscoveryDriver {
    private val registration = Mutex()
    private val active = AtomicReference<Job?>()

    override fun updateLocalDeviceName(name: String) {
        onUpdateDeviceName(name)
    }

    override fun discoverPeers(): Flow<List<PeerDevice>> =
        callbackFlow {
            registration.withLock {
                val job = coroutineContext.job
                active.set(job)
                val instances = mutableListOf<JmDNS>()
                val peers = mutableMapOf<Pair<Inet4Address, String>, PeerDevice>()
                val currentIdentity = identityProvider()
                val attributes =
                    mapOf(
                        "id" to currentIdentity.id,
                        "name" to currentIdentity.name,
                        "os" to currentIdentity.os.name,
                        "trusted" to "false",
                    )
                val serviceName = "Sendrift-${currentIdentity.id}"
                var lastFailure: IOException? = null
                try {
                    val port = transport.startServer()
                    for (address in localAddresses()) {
                        var dns: JmDNS? = null
                        try {
                            dns = JmDNS.create(address)
                            dns.addServiceListener(
                                SERVICE_TYPE,
                                object : ServiceListener {
                                    override fun serviceAdded(event: ServiceEvent) {
                                        event.dns.requestServiceInfo(event.type, event.name, true)
                                    }

                                    override fun serviceRemoved(event: ServiceEvent) {
                                        synchronized(peers) {
                                            peers.remove(address to event.name)
                                            trySend(peers.values.distinctBy { it.id }.sortedBy { it.name })
                                        }
                                    }

                                    override fun serviceResolved(event: ServiceEvent) {
                                        val info = event.info
                                        val host = info.inet4Addresses.firstOrNull()?.hostAddress ?: return
                                        val txt =
                                            TXT_KEYS
                                                .mapNotNull { key ->
                                                    info.getPropertyString(key)?.let { key to it }
                                                }.toMap()
                                        if (isSelfDiscoveredPeer(event.name, txt, identity.id, serviceName)) return
                                        synchronized(peers) {
                                            peers[address to event.name] =
                                                parseDiscoveredPeer(event.name, host, info.port, txt)
                                            trySend(peers.values.distinctBy { it.id }.sortedBy { it.name })
                                        }
                                    }
                                },
                            )
                            dns.registerService(
                                ServiceInfo.create(
                                    SERVICE_TYPE,
                                    serviceName,
                                    port,
                                    0,
                                    0,
                                    attributes + mapOf("port" to port.toString(), "host" to address.hostAddress),
                                ),
                            )
                            instances.add(dns)
                        } catch (failure: IOException) {
                            lastFailure = failure
                            val ignoredDnsCloseResult = runCatching { dns?.close() }
                        }
                    }
                    if (instances.isEmpty()) {
                        val reason = lastFailure?.message ?: "No multicast-capable IPv4 interface is available"
                        throw IOException("Local discovery failed: $reason", lastFailure)
                    }
                    synchronized(peers) {
                        trySend(peers.values.distinctBy { it.id }.sortedBy { it.name })
                    }
                    awaitClose()
                } finally {
                    instances.forEach { dns -> val ignoredDnsCloseResult = runCatching { dns.close() } }
                    active.compareAndSet(job, null)
                }
            }
        }.conflate().flowOn(Dispatchers.IO)

    override suspend fun stop() {
        active.get()?.cancelAndJoin()
    }

    private fun localAddresses(): List<Inet4Address> =
        NetworkInterface
            .getNetworkInterfaces()
            .toList()
            .filter { it.isUp && !it.isLoopback && it.supportsMulticast() }
            .flatMap { it.inetAddresses.toList().filterIsInstance<Inet4Address>() }
            .distinct()

    private companion object {
        const val SERVICE_TYPE = "_sendrift._tcp.local."
        val TXT_KEYS = listOf("id", "name", "os", "trusted", "port")
    }
}
