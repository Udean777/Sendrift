package id.sendrift.com.features.transfer.presentation

import id.sendrift.com.features.transfer.domain.DeviceOS
import kotlin.math.abs
import kotlin.math.round

fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "${formatOneDecimal(kb)} KB"
    val mb = kb / 1024.0
    if (mb < 1024.0) return "${formatOneDecimal(mb)} MB"
    val gb = mb / 1024.0
    return "${formatOneDecimal(gb)} GB"
}

fun formatThroughput(bytesPerSecond: Long): String = "${formatBytes(bytesPerSecond)}/s"

fun formatOneDecimal(value: Double): String {
    val tenths = round(value * 10.0).toLong()
    val whole = tenths / 10L
    val frac = abs(tenths % 10L)
    return "$whole.$frac"
}

fun DeviceOS.displayLabel(): String =
    when (this) {
        DeviceOS.ANDROID -> "Android"
        DeviceOS.IOS -> "iOS"
        DeviceOS.MACOS -> "macOS"
        DeviceOS.WINDOWS -> "Windows"
        DeviceOS.LINUX -> "Linux"
        DeviceOS.WEB -> "Web"
    }
