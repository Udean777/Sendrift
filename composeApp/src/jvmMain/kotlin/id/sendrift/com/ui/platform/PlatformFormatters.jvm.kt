package id.sendrift.com.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.io.File
import java.text.DateFormat
import java.util.Date
import javax.imageio.ImageIO

actual fun formatTimestamp(epochMs: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(epochMs))

private val desktopImageExtensions =
    setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "ico")

@Composable
actual fun rememberImagePreview(
    savedUri: String?,
    mimeType: String,
    fileName: String,
): ImageBitmap? =
    remember(savedUri, mimeType, fileName) {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val isImage = mimeType.startsWith("image/", ignoreCase = true) || ext in desktopImageExtensions
        if (savedUri.isNullOrBlank() || !isImage) {
            null
        } else {
            runCatching {
                val file = File(savedUri)
                if (!file.isFile || file.length() > 16L * 1024L * 1024L) {
                    null
                } else {
                    ImageIO.read(file)?.toComposeImageBitmap()
                }
            }.getOrNull()
        }
    }
