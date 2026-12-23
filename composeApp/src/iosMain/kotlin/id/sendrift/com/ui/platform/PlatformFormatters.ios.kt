package id.sendrift.com.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.Image
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.posix.memcpy

actual fun formatTimestamp(epochMs: Long): String {
    val formatter =
        NSDateFormatter().apply {
            dateStyle = NSDateFormatterMediumStyle
            timeStyle = NSDateFormatterShortStyle
        }
    val date = NSDate.dateWithTimeIntervalSince1970(epochMs.toDouble() / 1000.0)
    return formatter.stringFromDate(date)
}

private val iosImageExtensions =
    setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif")

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun rememberImagePreview(
    savedUri: String?,
    mimeType: String,
    fileName: String,
): ImageBitmap? =
    remember(savedUri, mimeType, fileName) {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val isImage = mimeType.startsWith("image/", ignoreCase = true) || ext in iosImageExtensions
        if (savedUri.isNullOrBlank() || !isImage) {
            null
        } else {
            runCatching {
                val url =
                    if (savedUri.contains("://")) {
                        NSURL.URLWithString(savedUri)
                    } else {
                        NSURL.fileURLWithPath(savedUri)
                    } ?: return@runCatching null
                val data = NSData.dataWithContentsOfURL(url) ?: return@runCatching null
                val length = data.length.toInt()
                if (length <= 0 || length > 16 * 1024 * 1024) return@runCatching null
                val bytes = ByteArray(length)
                bytes.usePinned { pinned ->
                    memcpy(pinned.addressOf(0), data.bytes, data.length)
                }
                Image.makeFromEncoded(bytes).toComposeImageBitmap()
            }.getOrNull()
        }
    }
