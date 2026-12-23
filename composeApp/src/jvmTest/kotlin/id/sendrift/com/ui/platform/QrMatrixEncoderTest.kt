package id.sendrift.com.ui.platform

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlin.test.Test
import kotlin.test.assertEquals

class QrMatrixEncoderTest {
    @Test
    fun encodedQrMatrixDecodesCleanlyWithZxing() {
        val payloads =
            listOf(
                "https://sendrift.pages.dev/app#room=ABCD1234",
                "https://sendrift.pages.dev/app#invite=tok_1234567890abcdef_ABCDEF",
                "sendrift://pair?room=XY99ZT",
                "Short",
                "https://sendrift.pages.dev/app#invite=very-long-private-relay-invitation-token-0123456789abcdef0123456789abcdef",
            )
        val reader = QRCodeReader()
        for (payload in payloads) {
            val matrix = QrMatrixEncoder.encode(payload)
            val quiet = 4
            val scale = 4
            val imgSize = (matrix.size + quiet * 2) * scale
            val pixels = IntArray(imgSize * imgSize) { 0xFFFFFFFF.toInt() }
            for (y in 0 until matrix.size) {
                for (x in 0 until matrix.size) {
                    if (matrix[x, y]) {
                        val px0 = (x + quiet) * scale
                        val py0 = (y + quiet) * scale
                        for (dy in 0 until scale) {
                            for (dx in 0 until scale) {
                                pixels[(py0 + dy) * imgSize + (px0 + dx)] = 0xFF000000.toInt()
                            }
                        }
                    }
                }
            }
            val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(imgSize, imgSize, pixels)))
            val decoded = reader.decode(bitmap)
            assertEquals(payload, decoded.text, "Failed to decode QR payload: $payload")
        }
    }
}
