package id.sendrift.com.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

expect fun formatTimestamp(epochMs: Long): String

@Composable
expect fun rememberImagePreview(
    savedUri: String?,
    mimeType: String,
    fileName: String,
): ImageBitmap?

fun formatOneDecimalSeconds(durationMs: Long): String {
    val tenths = ((durationMs.coerceAtLeast(0L) + 50L) / 100L)
    val whole = tenths / 10L
    val frac = tenths % 10L
    return "$whole.${frac}s"
}
