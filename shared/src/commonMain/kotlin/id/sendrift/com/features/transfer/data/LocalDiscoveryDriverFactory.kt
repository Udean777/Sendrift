package id.sendrift.com.features.transfer.data

import id.sendrift.com.core.util.parseEnumOrDefault
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.PeerSessionTransport

const val SENDRIFT_SERVICE_TYPE_ANDROID = "_sendrift._tcp."
const val SENDRIFT_SERVICE_TYPE_APPLE = "_sendrift._tcp"
const val SENDRIFT_DEFAULT_PORT = 53317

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
    val id = txtAttributes["id"]?.takeIf { it.isNotBlank() } ?: serviceName
    val os = parseEnumOrDefault(txtAttributes["os"], fallbackOs)
    val trusted = txtAttributes["trusted"]?.trim()?.lowercase() in setOf("true", "1", "yes")
    val displayName = txtAttributes["name"]?.takeIf { it.isNotBlank() } ?: serviceName
    val txtPort = txtAttributes["port"]?.trim()?.toIntOrNull()?.takeIf { it > 0 }
    val resolvedPort =
        when {
            port > 0 -> port
            txtPort != null -> txtPort
            else -> SENDRIFT_DEFAULT_PORT
        }

    return PeerDevice(
        id = id,
        name = displayName,
        os = os,
        host = host,
        port = resolvedPort,
        isTrusted = trusted,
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
