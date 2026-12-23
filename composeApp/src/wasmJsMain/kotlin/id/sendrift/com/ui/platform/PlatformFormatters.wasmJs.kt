@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package id.sendrift.com.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image

@JsFun("(epochMs) => new Date(epochMs).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' })")
private external fun jsFormatDateTime(epochMs: Double): String

@JsFun(
    "(url, onLoaded, onError) => {" +
        " fetch(url)" +
        "  .then(r => r.arrayBuffer())" +
        "  .then(buf => onLoaded(new Int8Array(buf)))" +
        "  .catch(() => onError());" +
        " }",
)
private external fun jsFetchBytes(
    url: String,
    onLoaded: (JsAny) -> Unit,
    onError: () -> Unit,
)

@JsFun("(arr) => arr.length")
private external fun jsInt8Length(arr: JsAny): Int

@JsFun("(arr, i) => arr[i]")
private external fun jsInt8Get(
    arr: JsAny,
    i: Int,
): Byte

actual fun formatTimestamp(epochMs: Long): String = jsFormatDateTime(epochMs.toDouble())

private val webImageExtensions =
    setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "ico", "svg")

@Composable
actual fun rememberImagePreview(
    savedUri: String?,
    mimeType: String,
    fileName: String,
): ImageBitmap? {
    var bitmap by remember(savedUri, mimeType, fileName) { mutableStateOf<ImageBitmap?>(null) }
    val ext = fileName.substringAfterLast('.', "").lowercase()
    val isImage = mimeType.startsWith("image/", ignoreCase = true) || ext in webImageExtensions

    LaunchedEffect(savedUri, isImage) {
        bitmap = null
        if (!savedUri.isNullOrBlank() && isImage) {
            jsFetchBytes(
                url = savedUri,
                onLoaded = { arr ->
                    val len = jsInt8Length(arr)
                    if (len in 1..(16 * 1024 * 1024)) {
                        val bytes = ByteArray(len) { idx -> jsInt8Get(arr, idx) }
                        bitmap = runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
                    }
                },
                onError = { bitmap = null },
            )
        }
    }
    return bitmap
}
