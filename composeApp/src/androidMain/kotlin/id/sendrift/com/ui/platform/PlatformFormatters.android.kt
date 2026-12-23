package id.sendrift.com.ui.platform

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import java.text.DateFormat
import java.util.Date

actual fun formatTimestamp(epochMs: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(epochMs))

private val androidImageExtensions =
    setOf("png", "jpg", "jpeg", "avif", "webp", "gif", "svg", "bmp", "ico", "tif", "tiff", "heic", "heif", "jxl")

@Composable
actual fun rememberImagePreview(
    savedUri: String?,
    mimeType: String,
    fileName: String,
): ImageBitmap? {
    val context = LocalContext.current
    return remember(context, savedUri, mimeType, fileName) {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val isImage = mimeType.startsWith("image/", ignoreCase = true) || ext in androidImageExtensions
        if (savedUri.isNullOrBlank() || !isImage) {
            null
        } else {
            runCatching {
                val uri = Uri.parse(savedUri)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                }
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                val sample = if (maxDim > 640) (maxDim / 320).coerceAtLeast(1) else 1
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)?.asImageBitmap()
                }
            }.getOrNull()
        }
    }
}
