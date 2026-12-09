package id.sendrift.com.core.di

import id.sendrift.com.features.transfer.domain.DeviceOS
import java.nio.file.Files
import java.nio.file.Path

internal object DesktopDirectories {
    private val home = Path.of(System.getProperty("user.home"))
    val os =
        when {
            System.getProperty("os.name").startsWith("Mac", ignoreCase = true) -> DeviceOS.MACOS
            System.getProperty("os.name").startsWith("Windows", ignoreCase = true) -> DeviceOS.WINDOWS
            else -> DeviceOS.LINUX
        }

    val data: Path
        get() =
            when (os) {
                DeviceOS.MACOS -> home.resolve("Library/Application Support/Sendrift")
                DeviceOS.WINDOWS -> (environmentPath("LOCALAPPDATA") ?: home.resolve("AppData/Local")).resolve("Sendrift")
                DeviceOS.LINUX,
                DeviceOS.ANDROID,
                DeviceOS.IOS,
                DeviceOS.WEB,
                -> (environmentPath("XDG_DATA_HOME") ?: home.resolve(".local/share")).resolve("sendrift")
            }

    val downloads: Path
        get() = (if (os == DeviceOS.LINUX) linuxDownloads() else home.resolve("Downloads")).resolve("Sendrift")

    private fun linuxDownloads(): Path {
        val config = (environmentPath("XDG_CONFIG_HOME") ?: home.resolve(".config")).resolve("user-dirs.dirs")
        val value =
            if (Files.isReadable(config)) {
                runCatching {
                    Files
                        .readAllLines(config)
                        .firstOrNull { it.startsWith("XDG_DOWNLOAD_DIR=\"") && it.endsWith('"') }
                        ?.substringAfter('"')
                        ?.dropLast(1)
                }.getOrNull()
            } else {
                null
            }
        return value
            ?.let { Path.of(it.replace("\$HOME", home.toString())) }
            ?.takeIf { it.isAbsolute } ?: home.resolve("Downloads")
    }

    private fun environmentPath(name: String): Path? =
        System
            .getenv(name)
            ?.takeIf { it.isNotBlank() }
            ?.let { Path.of(it) }
            ?.takeIf { it.isAbsolute }
}
