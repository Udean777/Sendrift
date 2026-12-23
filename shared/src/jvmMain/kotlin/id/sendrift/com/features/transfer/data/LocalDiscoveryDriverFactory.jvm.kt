package id.sendrift.com.features.transfer.data

import id.sendrift.com.core.di.DesktopDirectories
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import kotlinx.coroutines.flow.MutableStateFlow
import java.net.InetAddress
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.UUID

@Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
actual class LocalDiscoveryDriverFactory(
    dataDirectory: Path,
    private val downloadsDirectory: Path,
) {
    private val identityState =
        MutableStateFlow(
            LocalDeviceIdentity(
                id = loadDeviceId(dataDirectory),
                name =
                    runCatching { InetAddress.getLocalHost().hostName.substringBefore('.') }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() }
                        ?.take(60) ?: "Sendrift Desktop",
                os = DesktopDirectories.os,
            ),
        )
    private val transport =
        JvmPeerSessionTransport(
            identity = identityState.value,
            downloadsDirectory = downloadsDirectory,
            identityProvider = { identityState.value },
        )

    actual fun create(): LocalDiscoveryDriver =
        JvmLocalDiscoveryDriver(
            identity = identityState.value,
            transport = transport,
            identityProvider = { identityState.value },
            onUpdateDeviceName = { name ->
                identityState.value = identityState.value.copy(name = name)
            },
        )

    actual fun createPeerSessionTransport(): PeerSessionTransport = transport

    internal actual fun localIdentity(): LocalDeviceIdentity = identityState.value

    internal actual fun createTransferStorage(): PlatformTransferStorage = JvmIncomingStorage(downloadsDirectory)
}

@Synchronized
private fun loadDeviceId(directory: Path): String {
    Files.createDirectories(directory)
    val identity = directory.resolve("device-id")
    FileChannel.open(directory.resolve("device-id.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
        channel.lock().use {
            if (Files.exists(identity)) {
                return UUID.fromString(Files.readString(identity).trim()).toString()
            }
            val id = UUID.randomUUID().toString()
            val temporary = Files.createTempFile(directory, "device-id-", ".tmp")
            try {
                Files.writeString(temporary, id)
                Files.move(temporary, identity, StandardCopyOption.ATOMIC_MOVE)
            } finally {
                Files.deleteIfExists(temporary)
            }
            return id
        }
    }
}
