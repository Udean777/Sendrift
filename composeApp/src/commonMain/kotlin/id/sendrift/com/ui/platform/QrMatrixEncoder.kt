package id.sendrift.com.ui.platform

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Pure-Kotlin QR matrix representation so QR codes render identically on Android,
 * Desktop, iOS, and Web Wasm without JVM-only dependencies.
 */
class QrMatrix(
    val size: Int,
    private val modules: BooleanArray,
) {
    init {
        require(size > 0 && modules.size == size * size) {
            "Invalid QR matrix dimensions: size=$size, modules=${modules.size}"
        }
    }

    operator fun get(
        x: Int,
        y: Int,
    ): Boolean = modules[y * size + x]
}

@Composable
fun QrCodeCanvas(
    content: String,
    modifier: Modifier = Modifier,
    size: Dp = 180.dp,
    quietZonePadding: Dp = 12.dp,
    cornerRadius: Dp = 14.dp,
    darkColor: Color = Color(0xFF101023),
    lightColor: Color = Color.White,
) {
    val matrix = remember(content) { QrMatrixEncoder.encode(content) }
    Box(
        modifier =
            modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius))
                .background(lightColor)
                .padding(quietZonePadding),
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val moduleSize = this.size.width / matrix.size.toFloat()
            for (y in 0 until matrix.size) {
                for (x in 0 until matrix.size) {
                    if (matrix[x, y]) {
                        drawRect(
                            color = darkColor,
                            topLeft = Offset(x * moduleSize, y * moduleSize),
                            size = Size(moduleSize + 0.5f, moduleSize + 0.5f),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Self-contained QR Code encoder (Byte mode, ECC Level M, Versions 1..10, up to 213 UTF-8 bytes).
 */
object QrMatrixEncoder {
    private const val ECC_LEVEL_M_FORMAT_ID = 0 // ECC M = 00

    private data class VersionSpec(
        val version: Int,
        val totalCodewords: Int,
        val eccCodewordsPerBlock: Int,
        val numBlocksGroup1: Int,
        val dataCodewordsGroup1: Int,
        val numBlocksGroup2: Int = 0,
        val dataCodewordsGroup2: Int = 0,
        val alignmentCenters: IntArray,
    ) {
        val totalDataCodewords: Int
            get() = numBlocksGroup1 * dataCodewordsGroup1 + numBlocksGroup2 * dataCodewordsGroup2
    }

    // Standard ISO/IEC 18004 specs for Error Correction Level M, Versions 1..10.
    private val VERSION_SPECS =
        listOf(
            VersionSpec(1, 26, 10, 1, 16, alignmentCenters = intArrayOf()),
            VersionSpec(2, 44, 16, 1, 28, alignmentCenters = intArrayOf(6, 18)),
            VersionSpec(3, 70, 26, 1, 44, alignmentCenters = intArrayOf(6, 22)),
            VersionSpec(4, 100, 18, 2, 32, alignmentCenters = intArrayOf(6, 26)),
            VersionSpec(5, 134, 24, 2, 43, alignmentCenters = intArrayOf(6, 30)),
            VersionSpec(6, 172, 16, 4, 27, alignmentCenters = intArrayOf(6, 34)),
            VersionSpec(7, 196, 18, 4, 31, alignmentCenters = intArrayOf(6, 22, 38)),
            VersionSpec(8, 242, 22, 2, 38, 2, 39, alignmentCenters = intArrayOf(6, 24, 42)),
            VersionSpec(9, 292, 22, 3, 36, 2, 37, alignmentCenters = intArrayOf(6, 26, 46)),
            VersionSpec(10, 346, 26, 4, 43, 1, 44, alignmentCenters = intArrayOf(6, 28, 50)),
        )

    fun encode(text: String): QrMatrix {
        val payload = text.encodeToByteArray()
        val spec = selectVersion(payload.size)
        val dataCodewords = encodeByteModeData(payload, spec)
        val finalCodewords = interleaveWithEcc(dataCodewords, spec)
        return buildBestMatrix(spec, finalCodewords)
    }

    private fun selectVersion(byteLength: Int): VersionSpec =
        VERSION_SPECS.firstOrNull { spec ->
            val countBits = if (spec.version <= 9) 8 else 16
            val totalBitsNeeded = 4 + countBits + byteLength * 8
            totalBitsNeeded <= spec.totalDataCodewords * 8
        } ?: error("QR payload too long ($byteLength bytes); max supported is 213 bytes.")

    private fun encodeByteModeData(
        payload: ByteArray,
        spec: VersionSpec,
    ): IntArray {
        val bits = BitBuffer()
        // Mode indicator: Byte = 0100
        bits.append(0b0100, 4)
        // Character count indicator
        val countBits = if (spec.version <= 9) 8 else 16
        bits.append(payload.size, countBits)
        for (b in payload) {
            bits.append(b.toInt() and 0xFF, 8)
        }

        val capacityBits = spec.totalDataCodewords * 8
        val terminatorBits = minOf(4, capacityBits - bits.length)
        bits.append(0, terminatorBits)
        while (bits.length % 8 != 0) {
            bits.append(0, 1)
        }

        val padBytes = intArrayOf(0xEC, 0x11)
        var padIndex = 0
        while (bits.length < capacityBits) {
            bits.append(padBytes[padIndex and 1], 8)
            padIndex++
        }
        return bits.toByteIntArray()
    }

    private fun interleaveWithEcc(
        data: IntArray,
        spec: VersionSpec,
    ): IntArray {
        val blocks = mutableListOf<IntArray>()
        val eccBlocks = mutableListOf<IntArray>()
        val generator = reedSolomonDivisor(spec.eccCodewordsPerBlock)
        var offset = 0

        repeat(spec.numBlocksGroup1) {
            val block = data.copyOfRange(offset, offset + spec.dataCodewordsGroup1)
            offset += spec.dataCodewordsGroup1
            blocks += block
            eccBlocks += reedSolomonRemainder(block, generator)
        }
        repeat(spec.numBlocksGroup2) {
            val block = data.copyOfRange(offset, offset + spec.dataCodewordsGroup2)
            offset += spec.dataCodewordsGroup2
            blocks += block
            eccBlocks += reedSolomonRemainder(block, generator)
        }

        val result = IntArray(spec.totalCodewords)
        var out = 0
        val maxDataLen = maxOf(spec.dataCodewordsGroup1, spec.dataCodewordsGroup2)
        for (i in 0 until maxDataLen) {
            for (block in blocks) {
                if (i < block.size) {
                    result[out++] = block[i]
                }
            }
        }
        for (i in 0 until spec.eccCodewordsPerBlock) {
            for (ecc in eccBlocks) {
                result[out++] = ecc[i]
            }
        }
        return result
    }

    private fun buildBestMatrix(
        spec: VersionSpec,
        codewords: IntArray,
    ): QrMatrix {
        val size = spec.version * 4 + 17
        val baseModules = BooleanArray(size * size)
        val isFunction = BooleanArray(size * size)

        fun setFunction(
            x: Int,
            y: Int,
            dark: Boolean,
        ) {
            val idx = y * size + x
            baseModules[idx] = dark
            isFunction[idx] = true
        }

        // Finder patterns + separators
        drawFinderPattern(0, 0, size, ::setFunction)
        drawFinderPattern(size - 7, 0, size, ::setFunction)
        drawFinderPattern(0, size - 7, size, ::setFunction)

        // Timing patterns
        for (i in 8 until size - 8) {
            val dark = i % 2 == 0
            setFunction(6, i, dark)
            setFunction(i, 6, dark)
        }

        // Alignment patterns
        val centers = spec.alignmentCenters
        for (cy in centers) {
            for (cx in centers) {
                val overlapsFinder =
                    (cx <= 8 && cy <= 8) ||
                        (cx >= size - 9 && cy <= 8) ||
                        (cx <= 8 && cy >= size - 9)
                if (!overlapsFinder) {
                    drawAlignmentPattern(cx, cy, ::setFunction)
                }
            }
        }

        // Reserve format information areas (plus dark module)
        for (i in 0..8) {
            if (i != 6) {
                setFunction(8, i, false)
                setFunction(i, 8, false)
            }
        }
        for (i in 0..7) {
            setFunction(size - 1 - i, 8, false)
            setFunction(8, size - 1 - i, false)
        }
        setFunction(8, size - 8, true) // Dark module

        // Version info (versions >= 7)
        if (spec.version >= 7) {
            drawVersionInfo(spec.version, size, ::setFunction)
        }

        // Place data bits in zig-zag order
        val totalBits = codewords.size * 8
        var bitIdx = 0
        var upward = true
        var rightCol = size - 1
        while (rightCol >= 1) {
            if (rightCol == 6) rightCol--
            for (step in 0 until size) {
                val y = if (upward) size - 1 - step else step
                for (dx in 0..1) {
                    val x = rightCol - dx
                    val idx = y * size + x
                    if (!isFunction[idx]) {
                        val dark =
                            if (bitIdx < totalBits) {
                                val byteVal = codewords[bitIdx ushr 3]
                                ((byteVal ushr (7 - (bitIdx and 7))) and 1) == 1
                            } else {
                                false
                            }
                        baseModules[idx] = dark
                        bitIdx++
                    }
                }
            }
            upward = !upward
            rightCol -= 2
        }

        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        var bestModules = baseModules
        for (mask in 0..7) {
            val candidate = baseModules.copyOf()
            applyMask(candidate, isFunction, size, mask)
            applyFormatInfo(candidate, size, mask)
            val penalty = computePenalty(candidate, size)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestMask = mask
                bestModules = candidate
            }
        }
        // Keep bestMask referenced cleanly
        check(bestMask in 0..7)
        return QrMatrix(size, bestModules)
    }

    private fun drawFinderPattern(
        left: Int,
        top: Int,
        size: Int,
        setFn: (Int, Int, Boolean) -> Unit,
    ) {
        for (dy in -1..7) {
            for (dx in -1..7) {
                val x = left + dx
                val y = top + dy
                if (x in 0 until size && y in 0 until size) {
                    val dist = maxOf(kotlin.math.abs(dx - 3), kotlin.math.abs(dy - 3))
                    val dark = dist != 2 && dist != 4
                    setFn(x, y, dark)
                }
            }
        }
    }

    private fun drawAlignmentPattern(
        cx: Int,
        cy: Int,
        setFn: (Int, Int, Boolean) -> Unit,
    ) {
        for (dy in -2..2) {
            for (dx in -2..2) {
                val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                setFn(cx + dx, cy + dy, dist != 1)
            }
        }
    }

    private fun drawVersionInfo(
        version: Int,
        size: Int,
        setFn: (Int, Int, Boolean) -> Unit,
    ) {
        var rem = version
        repeat(12) {
            rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25)
        }
        val bits = (version shl 12) or rem
        for (i in 0 until 18) {
            val bit = ((bits ushr i) and 1) == 1
            val a = size - 11 + i % 3
            val b = i / 3
            setFn(a, b, bit)
            setFn(b, a, bit)
        }
    }

    private fun applyMask(
        modules: BooleanArray,
        isFunction: BooleanArray,
        size: Int,
        mask: Int,
    ) {
        for (y in 0 until size) {
            for (x in 0 until size) {
                val idx = y * size + x
                if (isFunction[idx]) continue
                val invert =
                    when (mask) {
                        0 -> (x + y) % 2 == 0
                        1 -> y % 2 == 0
                        2 -> x % 3 == 0
                        3 -> (x + y) % 3 == 0
                        4 -> (x / 3 + y / 2) % 2 == 0
                        5 -> (x * y) % 2 + (x * y) % 3 == 0
                        6 -> ((x * y) % 2 + (x * y) % 3) % 2 == 0
                        7 -> ((x + y) % 2 + (x * y) % 3) % 2 == 0
                        else -> false
                    }
                if (invert) {
                    modules[idx] = !modules[idx]
                }
            }
        }
    }

    private fun applyFormatInfo(
        modules: BooleanArray,
        size: Int,
        mask: Int,
    ) {
        val data = (ECC_LEVEL_M_FORMAT_ID shl 3) or mask
        var rem = data
        repeat(10) {
            rem = (rem shl 1) xor ((rem ushr 9) * 0x537)
        }
        val bits = ((data shl 10) or rem) xor 0x5412

        for (i in 0..5) {
            modules[i * size + 8] = ((bits ushr i) and 1) == 1
        }
        modules[7 * size + 8] = ((bits ushr 6) and 1) == 1
        modules[8 * size + 8] = ((bits ushr 7) and 1) == 1
        modules[8 * size + 7] = ((bits ushr 8) and 1) == 1
        for (i in 9..14) {
            modules[8 * size + (14 - i)] = ((bits ushr i) and 1) == 1
        }

        for (i in 0..7) {
            modules[8 * size + (size - 1 - i)] = ((bits ushr i) and 1) == 1
        }
        for (i in 8..14) {
            modules[(size - 15 + i) * size + 8] = ((bits ushr i) and 1) == 1
        }
        modules[(size - 8) * size + 8] = true
    }

    private fun computePenalty(
        modules: BooleanArray,
        size: Int,
    ): Int {
        var penalty = 0

        // Rule 1: adjacent modules in row/column
        for (y in 0 until size) {
            var runColor = modules[y * size]
            var runLen = 1
            for (x in 1 until size) {
                val c = modules[y * size + x]
                if (c == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runColor = c
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }
        for (x in 0 until size) {
            var runColor = modules[x]
            var runLen = 1
            for (y in 1 until size) {
                val c = modules[y * size + x]
                if (c == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runColor = c
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }

        // Rule 2: 2x2 blocks
        for (y in 0 until size - 1) {
            for (x in 0 until size - 1) {
                val c = modules[y * size + x]
                if (
                    c == modules[y * size + x + 1] &&
                    c == modules[(y + 1) * size + x] &&
                    c == modules[(y + 1) * size + x + 1]
                ) {
                    penalty += 3
                }
            }
        }

        // Rule 3: finder-like patterns in rows/cols
        for (y in 0 until size) {
            for (x in 0..size - 11) {
                if (matchesFinderLikeRow(modules, size, x, y)) penalty += 40
            }
        }
        for (x in 0 until size) {
            for (y in 0..size - 11) {
                if (matchesFinderLikeCol(modules, size, x, y)) penalty += 40
            }
        }

        // Rule 4: dark ratio balance
        var darkCount = 0
        for (m in modules) if (m) darkCount++
        val total = modules.size
        val k = kotlin.math.abs(darkCount * 20 - total * 10) / total
        penalty += k * 10

        return penalty
    }

    private val FINDER_LIKE_PATTERN_A =
        booleanArrayOf(true, false, true, true, true, false, true, false, false, false, false)
    private val FINDER_LIKE_PATTERN_B =
        booleanArrayOf(false, false, false, false, true, false, true, true, true, false, true)

    private fun matchesFinderLikeRow(
        m: BooleanArray,
        size: Int,
        x: Int,
        y: Int,
    ): Boolean {
        val base = y * size + x
        var matchA = true
        var matchB = true
        for (i in 0 until 11) {
            val v = m[base + i]
            if (v != FINDER_LIKE_PATTERN_A[i]) matchA = false
            if (v != FINDER_LIKE_PATTERN_B[i]) matchB = false
        }
        return matchA || matchB
    }

    private fun matchesFinderLikeCol(
        m: BooleanArray,
        size: Int,
        x: Int,
        y: Int,
    ): Boolean {
        var matchA = true
        var matchB = true
        for (i in 0 until 11) {
            val v = m[(y + i) * size + x]
            if (v != FINDER_LIKE_PATTERN_A[i]) matchA = false
            if (v != FINDER_LIKE_PATTERN_B[i]) matchB = false
        }
        return matchA || matchB
    }

    private fun reedSolomonDivisor(degree: Int): IntArray {
        val result = IntArray(degree)
        result[degree - 1] = 1
        var root = 1
        for (i in 0 until degree) {
            for (j in 0 until degree) {
                result[j] = gfMultiply(result[j], root)
                if (j + 1 < degree) {
                    result[j] = result[j] xor result[j + 1]
                }
            }
            root = gfMultiply(root, 0x02)
        }
        return result
    }

    private fun reedSolomonRemainder(
        data: IntArray,
        divisor: IntArray,
    ): IntArray {
        val result = IntArray(divisor.size)
        for (b in data) {
            val factor = b xor result[0]
            for (i in 0 until result.size - 1) {
                result[i] = result[i + 1]
            }
            result[result.size - 1] = 0
            for (i in divisor.indices) {
                result[i] = result[i] xor gfMultiply(divisor[i], factor)
            }
        }
        return result
    }

    private fun gfMultiply(
        x: Int,
        y: Int,
    ): Int {
        var a = x
        var b = y
        var z = 0
        for (i in 7 downTo 0) {
            z = (z shl 1) xor ((z ushr 7) * 0x11D)
            z = z xor (((b ushr i) and 1) * a)
        }
        return z
    }

    private class BitBuffer {
        private val bytes = mutableListOf<Int>()
        var length: Int = 0
            private set

        fun append(
            value: Int,
            bitCount: Int,
        ) {
            for (i in bitCount - 1 downTo 0) {
                val bit = (value ushr i) and 1
                if (length % 8 == 0) {
                    bytes += 0
                }
                val idx = length ushr 3
                bytes[idx] = (bytes[idx] shl 1) or bit
                length++
            }
        }

        fun toByteIntArray(): IntArray = bytes.toIntArray()
    }
}
