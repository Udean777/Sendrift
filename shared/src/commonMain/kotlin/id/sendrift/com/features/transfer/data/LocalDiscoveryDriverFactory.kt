package id.sendrift.com.features.transfer.data

import id.sendrift.com.core.util.parseEnumOrDefault
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.SENDRIFT_DEFAULT_PORT

const val SENDRIFT_SERVICE_TYPE_ANDROID = "_sendrift._tcp."
const val SENDRIFT_SERVICE_TYPE_APPLE = "_sendrift._tcp"

@Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
expect class LocalDiscoveryDriverFactory {
    fun create(): LocalDiscoveryDriver

    fun createPeerSessionTransport(): PeerSessionTransport

    internal fun localIdentity(): LocalDeviceIdentity

    internal fun createTransferStorage(): PlatformTransferStorage
}

internal fun parseDiscoveredPeer(
    serviceName: String,
    host: String,
    port: Int,
    txtAttributes: Map<String, String>,
    fallbackOs: DeviceOS = DeviceOS.ANDROID,
): PeerDevice {
    val id = txtAttributes["id"]?.takeIf(::isValidWireId) ?: serviceName.filter { it.code >= 32 && it.code != 127 }.take(256)
    val os = parseEnumOrDefault(txtAttributes["os"], fallbackOs)
    val displayName =
        (txtAttributes["name"] ?: serviceName)
            .filter { it.code >= 32 && it.code != 127 }
            .trim()
            .take(48)
            .ifBlank { "Nearby Device" }
    val txtPort = txtAttributes["port"]?.trim()?.toIntOrNull()?.takeIf { it in 1..65535 }
    val resolvedPort =
        when {
            port in 1..65535 -> port
            txtPort != null -> txtPort
            else -> SENDRIFT_DEFAULT_PORT
        }

    return PeerDevice(
        id = id,
        name = displayName,
        os = os,
        host = host,
        port = resolvedPort,
        isTrusted = false,
    )
}

internal fun isSelfDiscoveredPeer(
    serviceName: String,
    txtAttributes: Map<String, String>,
    localDeviceId: String,
    registeredServiceName: String?,
): Boolean {
    val advertisedId = txtAttributes["id"]?.takeIf { it.isNotBlank() }
    if (advertisedId != null && advertisedId == localDeviceId) return true
    return registeredServiceName != null && serviceName == registeredServiceName
}
