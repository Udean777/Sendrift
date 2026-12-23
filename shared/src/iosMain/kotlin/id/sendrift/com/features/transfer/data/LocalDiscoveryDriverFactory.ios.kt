package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.DiscoveryPermissionDeniedException
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.SENDRIFT_DEFAULT_PORT
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import platform.Foundation.NSLock
import platform.Foundation.NSUUID
import platform.Foundation.NSUserDefaults
import platform.Network.nw_advertise_descriptor_create_bonjour_service
import platform.Network.nw_advertise_descriptor_set_txt_record_object
import platform.Network.nw_browse_descriptor_create_bonjour_service
import platform.Network.nw_browse_descriptor_set_include_txt_record
import platform.Network.nw_browse_result_change_result_added
import platform.Network.nw_browse_result_change_result_removed
import platform.Network.nw_browse_result_change_txt_record_changed
import platform.Network.nw_browse_result_copy_endpoint
import platform.Network.nw_browse_result_copy_txt_record_object
import platform.Network.nw_browse_result_get_changes
import platform.Network.nw_browse_result_t
import platform.Network.nw_browser_cancel
import platform.Network.nw_browser_create
import platform.Network.nw_browser_set_browse_results_changed_handler
import platform.Network.nw_browser_set_queue
import platform.Network.nw_browser_set_state_changed_handler
import platform.Network.nw_browser_start
import platform.Network.nw_browser_state_failed
import platform.Network.nw_browser_state_ready
import platform.Network.nw_browser_state_waiting
import platform.Network.nw_browser_t
import platform.Network.nw_endpoint_get_bonjour_service_name
import platform.Network.nw_endpoint_get_port
import platform.Network.nw_endpoint_t
import platform.Network.nw_error_get_error_code
import platform.Network.nw_listener_t
import platform.Network.nw_parameters_create
import platform.Network.nw_parameters_set_include_peer_to_peer
import platform.Network.nw_txt_record_access_key
import platform.Network.nw_txt_record_create_dictionary
import platform.Network.nw_txt_record_set_key
import platform.UIKit.UIDevice
import platform.darwin.dispatch_queue_create
import platform.darwin.freeifaddrs
import platform.darwin.getifaddrs
import platform.darwin.ifaddrs
import platform.darwin.inet_ntop
import platform.posix.AF_INET
import platform.posix.INET_ADDRSTRLEN
import platform.posix.memcpy
import platform.posix.sockaddr_in

@Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
actual class LocalDiscoveryDriverFactory {
    private val identityState: MutableStateFlow<LocalDeviceIdentity> by lazy {
        MutableStateFlow(
            LocalDeviceIdentity(
                id = loadOrCreateDeviceId(),
                name =
                    NSUserDefaults.standardUserDefaults
                        .stringForKey("sendrift.deviceName")
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?: UIDevice.currentDevice.name.ifBlank { "iOS Device" },
                os = DeviceOS.IOS,
            ),
        )
    }

    private val sharedNode: IosLocalNetworkNode by lazy {
        IosLocalNetworkNode(
            identity = identityState.value,
            identityProvider = { identityState.value },
            onUpdateDeviceName = { name ->
                identityState.value = identityState.value.copy(name = name)
            },
        )
    }

    actual fun create(): LocalDiscoveryDriver = IosNwDiscoveryDriver(sharedNode)

    actual fun createPeerSessionTransport(): PeerSessionTransport = IosNwPeerSessionTransport(sharedNode)

    internal actual fun localIdentity(): LocalDeviceIdentity = identityState.value

    internal actual fun createTransferStorage(): PlatformTransferStorage = IosIncomingStorage()

    private companion object {
        const val KEY_DEVICE_ID = "sendrift_device_id"

        fun loadOrCreateDeviceId(): String {
            val defaults = NSUserDefaults.standardUserDefaults
            val existing = defaults.stringForKey(KEY_DEVICE_ID)?.takeIf { it.isNotBlank() }
            if (existing != null) return existing
            val generated = NSUUID().UUIDString()
            defaults.setObject(generated, forKey = KEY_DEVICE_ID)
            return generated
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
internal class IosLocalNetworkNode(
    val identity: LocalDeviceIdentity,
    private val identityProvider: () -> LocalDeviceIdentity = { identity },
    private val onUpdateDeviceName: (String) -> Unit = {},
) {
    private val endpointsLock = NSLock()
    private val discoveredEndpoints = mutableMapOf<String, nw_endpoint_t>()
    var activeListenerPort: Int = SENDRIFT_DEFAULT_PORT
    var activeListener: nw_listener_t = null

    fun currentIdentity(): LocalDeviceIdentity = identityProvider()

    fun updateDeviceName(name: String) {
        onUpdateDeviceName(name)
        activeListener?.let { listener ->
            platform.Network.nw_listener_set_advertise_descriptor(listener, createAdvertiseDescriptor())
        }
    }

    fun serviceName(): String = "Sendrift-${currentIdentity().id.take(8)}"

    fun putEndpoint(
        peerId: String,
        endpoint: nw_endpoint_t,
    ) {
        endpointsLock.lock()
        try {
            discoveredEndpoints[peerId] = endpoint
        } finally {
            endpointsLock.unlock()
        }
    }

    fun removeEndpoint(peerId: String) {
        endpointsLock.lock()
        try {
            discoveredEndpoints.remove(peerId)
        } finally {
            endpointsLock.unlock()
        }
    }

    fun endpointForPeer(peerId: String): nw_endpoint_t {
        endpointsLock.lock()
        return try {
            discoveredEndpoints[peerId]
        } finally {
            endpointsLock.unlock()
        }
    }

    fun createAdvertiseDescriptor(): platform.Network.nw_advertise_descriptor_t {
        val descriptor =
            nw_advertise_descriptor_create_bonjour_service(
                name = serviceName(),
                type = SENDRIFT_SERVICE_TYPE_APPLE,
                domain = "local.",
            )
        val activeIdentity = currentIdentity()
        val txt = nw_txt_record_create_dictionary()
        setTxt(txt, "id", activeIdentity.id)
        setTxt(txt, "name", activeIdentity.name)
        setTxt(txt, "os", activeIdentity.os.name)
        setTxt(txt, "trusted", "false")
        setTxt(txt, "port", activeListenerPort.toString())
        findLocalWifiIpv4()?.let { ip -> setTxt(txt, "host", ip) }
        nw_advertise_descriptor_set_txt_record_object(descriptor, txt)
        return descriptor
    }

    private fun setTxt(
        txt: platform.Network.nw_object_t,
        key: String,
        value: String,
    ) {
        val bytes = value.encodeToByteArray().asUByteArray()
        bytes.usePinned { pinned ->
            nw_txt_record_set_key(txt, key, pinned.addressOf(0), bytes.size.toULong())
        }
    }

    fun findLocalWifiIpv4(): String? =
        memScoped {
            val ifap = alloc<CPointerVar<ifaddrs>>()
            if (getifaddrs(ifap.ptr) != 0) return null
            try {
                var ptr = ifap.value
                while (ptr != null) {
                    val addr = ptr.pointed
                    val sa = addr.ifa_addr
                    val name = addr.ifa_name?.toKString()
                    if (sa != null && name != null && name.startsWith("en") && sa.pointed.sa_family.toInt() == AF_INET) {
                        val sin = sa.reinterpret<sockaddr_in>()
                        val buf = allocArray<ByteVar>(INET_ADDRSTRLEN)
                        val result = inet_ntop(AF_INET, sin.pointed.sin_addr.ptr, buf, INET_ADDRSTRLEN.convert())
                        if (result != null) {
                            val ip = result.toKString()
                            if (ip.isNotBlank() && !ip.startsWith("127.")) {
                                return ip
                            }
                        }
                    }
                    ptr = addr.ifa_next
                }
                null
            } finally {
                freeifaddrs(ifap.value)
            }
        }
}

@OptIn(ExperimentalForeignApi::class)
class IosNwDiscoveryDriver internal constructor(
    private val node: IosLocalNetworkNode,
) : LocalDiscoveryDriver {
    constructor() : this(
        IosLocalNetworkNode(
            LocalDeviceIdentity(
                id = NSUUID().UUIDString(),
                name = UIDevice.currentDevice.name.ifBlank { "iOS Device" },
                os = DeviceOS.IOS,
            ),
        ),
    )

    private var activeBrowser: nw_browser_t = null

    override fun discoverPeers(): Flow<List<PeerDevice>> =
        callbackFlow {
            val descriptor =
                nw_browse_descriptor_create_bonjour_service(
                    type = SENDRIFT_SERVICE_TYPE_APPLE,
                    domain = "local.",
                )
            nw_browse_descriptor_set_include_txt_record(descriptor, true)

            val parameters = nw_parameters_create()
            nw_parameters_set_include_peer_to_peer(parameters, true)

            val browser = nw_browser_create(descriptor, parameters)
            activeBrowser = browser

            val queue = dispatch_queue_create("id.sendrift.com.mdns", null)
            nw_browser_set_queue(browser, queue)

            val peersByServiceName = LinkedHashMap<String, PeerDevice>()

            nw_browser_set_state_changed_handler(browser) { state, error ->
                when (state) {
                    nw_browser_state_ready -> {
                        trySend(peersByServiceName.values.toList())
                    }

                    nw_browser_state_waiting -> {
                        val code = error?.let { nw_error_get_error_code(it) } ?: 0
                        if (code == -65555) {
                            close(DiscoveryPermissionDeniedException("Local network permission denied ($code)"))
                        }
                    }

                    nw_browser_state_failed -> {
                        val code = error?.let { nw_error_get_error_code(it) } ?: -1
                        close(IllegalStateException("NWBrowser failed (error $code)"))
                    }

                    else -> Unit
                }
            }

            nw_browser_set_browse_results_changed_handler(browser) { oldResult, newResult, _ ->
                val changes = nw_browse_result_get_changes(oldResult, newResult)
                val isRemoved = (changes and nw_browse_result_change_result_removed.toULong()) != 0uL
                val isAddedOrUpdated =
                    (changes and nw_browse_result_change_result_added.toULong()) != 0uL ||
                        (changes and nw_browse_result_change_txt_record_changed.toULong()) != 0uL

                if (isRemoved && oldResult != null) {
                    val endpoint = nw_browse_result_copy_endpoint(oldResult)
                    val serviceName = nw_endpoint_get_bonjour_service_name(endpoint)?.toKString()
                    if (serviceName != null) {
                        val removed = peersByServiceName.remove(serviceName)
                        if (removed != null) {
                            node.removeEndpoint(removed.id)
                        }
                    }
                }

                if (isAddedOrUpdated && newResult != null) {
                    val endpoint = nw_browse_result_copy_endpoint(newResult)
                    val serviceName = nw_endpoint_get_bonjour_service_name(endpoint)?.toKString()
                    if (serviceName != null) {
                        val txtAttrs = extractTxtAttributes(newResult)
                        if (
                            !isSelfDiscoveredPeer(
                                serviceName = serviceName,
                                txtAttributes = txtAttrs,
                                localDeviceId = node.identity.id,
                                registeredServiceName = node.serviceName(),
                            )
                        ) {
                            val port = nw_endpoint_get_port(endpoint).toInt()
                            val host = txtAttrs["host"]?.takeIf { it.isNotBlank() } ?: "$serviceName.local"
                            val peer =
                                parseDiscoveredPeer(
                                    serviceName = serviceName,
                                    host = host,
                                    port = port,
                                    txtAttributes = txtAttrs,
                                    fallbackOs = DeviceOS.IOS,
                                )
                            peersByServiceName[serviceName] = peer
                            if (endpoint != null) {
                                node.putEndpoint(peer.id, endpoint)
                            }
                        }
                    }
                }

                trySend(peersByServiceName.values.toList())
            }

            nw_browser_start(browser)

            awaitClose {
                nw_browser_cancel(browser)
                if (activeBrowser === browser) {
                    activeBrowser = null
                }
            }
        }

    override fun updateLocalDeviceName(name: String) {
        node.updateDeviceName(name)
    }

    override suspend fun stop() {
        activeBrowser?.let { nw_browser_cancel(it) }
        activeBrowser = null
    }

    private fun extractTxtAttributes(result: nw_browse_result_t): Map<String, String> {
        val txtRecord = nw_browse_result_copy_txt_record_object(result) ?: return emptyMap()
        val attributes = mutableMapOf<String, String>()
        for (key in listOf("id", "name", "os", "trusted", "host", "port")) {
            nw_txt_record_access_key(txtRecord, key) { _, _, valuePtr, valueLen ->
                if (valuePtr != null && valueLen > 0uL) {
                    val len = valueLen.toInt()
                    val bytes = ByteArray(len)
                    bytes.usePinned { pinned ->
                        memcpy(pinned.addressOf(0), valuePtr, valueLen)
                    }
                    attributes[key] = bytes.decodeToString()
                }
                true
            }
        }
        return attributes
    }
}
