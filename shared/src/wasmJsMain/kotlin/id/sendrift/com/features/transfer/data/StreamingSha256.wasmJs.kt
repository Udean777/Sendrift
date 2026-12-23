package id.sendrift.com.features.transfer.data

/**
 * Incremental pure-Kotlin SHA-256 for wasmJs where WebCrypto's `crypto.subtle.digest`
 * is async-only and cannot be invoked inside synchronous streaming calls.
 */
@Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
internal actual class StreamingSha256 actual constructor() {
    private val state =
        intArrayOf(
            0x6a09e667,
            0xbb67ae85.toInt(),
            0x3c6ef372,
            0xa54ff53a.toInt(),
            0x510e527f,
            0x9b05688c.toInt(),
            0x1f83d9ab,
            0x5be0cd19,
        )
    private val buffer = ByteArray(64)
    private var bufferLen = 0
    private var totalBytes = 0L
    private val w = IntArray(64)

    actual fun update(
        bytes: ByteArray,
        startIndex: Int,
        endIndex: Int,
    ) {
        if (endIndex <= startIndex) return
        var idx = startIndex
        totalBytes += (endIndex - startIndex)
        while (idx < endIndex) {
            val space = 64 - bufferLen
            val take = minOf(space, endIndex - idx)
            bytes.copyInto(buffer, destinationOffset = bufferLen, startIndex = idx, endIndex = idx + take)
            bufferLen += take
            idx += take
            if (bufferLen == 64) {
                compress(buffer)
                bufferLen = 0
            }
        }
    }

    actual fun digestHex(): String {
        val totalBits = totalBytes * 8L
        val pad = ByteArray(if (bufferLen < 56) 64 - bufferLen else 128 - bufferLen)
        pad[0] = 0x80.toByte()
        for (i in 0 until 8) {
            pad[pad.size - 1 - i] = ((totalBits ushr (i * 8)) and 0xFFL).toByte()
        }
        var offset = 0
        while (offset < pad.size) {
            val take = minOf(64 - bufferLen, pad.size - offset)
            pad.copyInto(buffer, destinationOffset = bufferLen, startIndex = offset, endIndex = offset + take)
            bufferLen += take
            offset += take
            if (bufferLen == 64) {
                compress(buffer)
                bufferLen = 0
            }
        }
        return buildString(64) {
            for (h in state) {
                for (shift in 28 downTo 0 step 4) {
                    append(((h ushr shift) and 0xF).toString(16))
                }
            }
        }
    }

    private fun compress(block: ByteArray) {
        for (i in 0 until 16) {
            val b = i * 4
            w[i] =
                ((block[b].toInt() and 0xFF) shl 24) or
                ((block[b + 1].toInt() and 0xFF) shl 16) or
                ((block[b + 2].toInt() and 0xFF) shl 8) or
                (block[b + 3].toInt() and 0xFF)
        }
        for (i in 16 until 64) {
            val s0 = w[i - 15].rotateRight(7) xor w[i - 15].rotateRight(18) xor (w[i - 15] ushr 3)
            val s1 = w[i - 2].rotateRight(17) xor w[i - 2].rotateRight(19) xor (w[i - 2] ushr 10)
            w[i] = w[i - 16] + s0 + w[i - 7] + s1
        }
        var a = state[0]
        var b = state[1]
        var c = state[2]
        var d = state[3]
        var e = state[4]
        var f = state[5]
        var g = state[6]
        var h = state[7]
        for (i in 0 until 64) {
            val s1 = e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)
            val ch = (e and f) xor (e.inv() and g)
            val temp1 = h + s1 + ch + K[i] + w[i]
            val s0 = a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)
            val maj = (a and b) xor (a and c) xor (b and c)
            val temp2 = s0 + maj
            h = g
            g = f
            f = e
            e = d + temp1
            d = c
            c = b
            b = a
            a = temp1 + temp2
        }
        state[0] += a
        state[1] += b
        state[2] += c
        state[3] += d
        state[4] += e
        state[5] += f
        state[6] += g
        state[7] += h
    }

    private companion object {
        private val K =
            intArrayOf(
                0x428a2f98,
                0x71374491,
                0xb5c0fbcf.toInt(),
                0xe9b5dba5.toInt(),
                0x3956c25b,
                0x59f111f1,
                0x923f82a4.toInt(),
                0xab1c5ed5.toInt(),
                0xd807aa98.toInt(),
                0x12835b01,
                0x243185be,
                0x550c7dc3,
                0x72be5d74,
                0x80deb1fe.toInt(),
                0x9bdc06a7.toInt(),
                0xc19bf174.toInt(),
                0xe49b69c1.toInt(),
                0xefbe4786.toInt(),
                0x0fc19dc6,
                0x240ca1cc,
                0x2de92c6f,
                0x4a7484aa,
                0x5cb0a9dc,
                0x76f988da,
                0x983e5152.toInt(),
                0xa831c66d.toInt(),
                0xb00327c8.toInt(),
                0xbf597fc7.toInt(),
                0xc6e00bf3.toInt(),
                0xd5a79147.toInt(),
                0x06ca6351,
                0x14292967,
                0x27b70a85,
                0x2e1b2138,
                0x4d2c6dfc,
                0x53380d13,
                0x650a7354,
                0x766a0abb,
                0x81c2c92e.toInt(),
                0x92722c85.toInt(),
                0xa2bfe8a1.toInt(),
                0xa81a664b.toInt(),
                0xc24b8b70.toInt(),
                0xc76c51a3.toInt(),
                0xd192e819.toInt(),
                0xd6990624.toInt(),
                0xf40e3585.toInt(),
                0x106aa070,
                0x19a4c116,
                0x1e376c08,
                0x2748774c,
                0x34b0bcb5,
                0x391c0cb3,
                0x4ed8aa4a,
                0x5b9cca4f,
                0x682e6ff3,
                0x748f82ee,
                0x78a5636f,
                0x84c87814.toInt(),
                0x8cc70208.toInt(),
                0x90befffa.toInt(),
                0xa4506ceb.toInt(),
                0xbef9a3f7.toInt(),
                0xc67178f2.toInt(),
            )
    }
}
