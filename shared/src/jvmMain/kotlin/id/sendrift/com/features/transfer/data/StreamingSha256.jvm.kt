package id.sendrift.com.features.transfer.data

import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.SHA256

@Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
internal actual class StreamingSha256 actual constructor() {
    private val hashFunction =
        CryptographyProvider.Default
            .get(SHA256)
            .hasher()
            .createHashFunction()

    actual fun update(
        bytes: ByteArray,
        startIndex: Int,
        endIndex: Int,
    ) {
        if (endIndex > startIndex) {
            hashFunction.update(bytes, startIndex, endIndex)
        }
    }

    actual fun digestHex(): String =
        hashFunction.hashToByteArray().joinToString(separator = "") { byte ->
            val value = byte.toInt() and 0xFF
            value.toString(16).padStart(2, '0')
        }
}
