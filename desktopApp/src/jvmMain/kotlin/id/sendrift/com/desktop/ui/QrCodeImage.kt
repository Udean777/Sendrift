package id.sendrift.com.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.awt.image.BufferedImage

@Composable
internal fun QrCodeImage(
    content: String,
    modifier: Modifier = Modifier,
) {
    val bitmap =
        remember(content) {
            renderDesktopQrBitmap(content, sizePx = 360)
        } ?: return
    Image(
        bitmap = bitmap,
        contentDescription = "Invitation QR code",
        modifier =
            modifier
                .size(160.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White)
                .padding(8.dp),
    )
}

private fun renderDesktopQrBitmap(
    content: String,
    sizePx: Int,
): ImageBitmap? =
    runCatching {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val image = BufferedImage(sizePx, sizePx, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until sizePx) {
            for (x in 0 until sizePx) {
                image.setRGB(x, y, if (matrix.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
            }
        }
        image.toComposeImageBitmap()
    }.getOrNull()
