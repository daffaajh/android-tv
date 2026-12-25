package com.anyfilm.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color

/**
 * Minimal pure-Kotlin QR Code encoder (Model 2, byte mode, EC level M,
 * versions 1..10). Covers pairing payloads up to ~200 bytes and works on every
 * KMP target without a platform dependency.
 */
object QrCode {
    private val ALIGNMENT_CENTERS = arrayOf(
        intArrayOf(),
        intArrayOf(6, 18),
        intArrayOf(6, 22),
        intArrayOf(6, 26),
        intArrayOf(6, 30),
        intArrayOf(6, 34),
        intArrayOf(6, 22, 38),
        intArrayOf(6, 24, 42),
        intArrayOf(6, 26, 46),
        intArrayOf(6, 28, 50),
    )

    // EC level M layout per version:
    // [ecCodewordsPerBlock, group1Blocks, group1DataCodewords, group2Blocks, group2DataCodewords]
    private val BLOCKS_M = arrayOf(
        intArrayOf(10, 1, 16, 0, 0),
        intArrayOf(16, 1, 28, 0, 0),
        intArrayOf(26, 1, 44, 0, 0),
        intArrayOf(18, 2, 32, 0, 0),
        intArrayOf(24, 2, 43, 0, 0),
        intArrayOf(16, 4, 27, 0, 0),
        intArrayOf(18, 4, 31, 0, 0),
        intArrayOf(22, 2, 38, 2, 39),
        intArrayOf(22, 3, 36, 2, 37),
        intArrayOf(26, 4, 43, 1, 44),
    )

    /** Returns square modules (true = dark) including the quiet zone. */
    fun encode(text: String, quietZone: Int = 4): List<List<Boolean>> {
        val raw = encodeMatrix(text)
        if (quietZone <= 0) return raw
        val size = raw.size
        val total = size + quietZone * 2
        return List(total) { y ->
            List(total) { x ->
                val sy = y - quietZone
                val sx = x - quietZone
                sy in 0 until size && sx in 0 until size && raw[sy][sx]
            }
        }
    }

    /** Returns the bare module matrix without quiet zone. */
    fun encodeMatrix(text: String): List<List<Boolean>> {
        val bytes = text.encodeToByteArray()
        val version = chooseVersion(bytes.size)
        val dataCodewords = buildDataCodewords(bytes, version)
        val allCodewords = addErrorCorrection(dataCodewords, version)
        val size = 17 + 4 * version
        val modules = Array(size) { BooleanArray(size) }
        val isFunction = Array(size) { BooleanArray(size) }

        fun setFunction(x: Int, y: Int, dark: Boolean) {
            if (x in 0 until size && y in 0 until size) {
                modules[y][x] = dark
                isFunction[y][x] = true
            }
        }

        // Timing patterns first; finder patterns overwrite their ends.
        for (i in 0 until size) {
            setFunction(6, i, i % 2 == 0)
            setFunction(i, 6, i % 2 == 0)
        }
        // Finder patterns + separators (9x9 centered on each corner).
        for ((cx, cy) in listOf(3 to 3, size - 4 to 3, 3 to size - 4)) {
            for (dy in -4..4) for (dx in -4..4) {
                val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                setFunction(cx + dx, cy + dy, dist != 2 && dist != 4)
            }
        }
        // Alignment patterns.
        val centers = ALIGNMENT_CENTERS[version - 1]
        for (cy in centers) for (cx in centers) {
            if (isFunction[cy][cx]) continue
            for (dy in -2..2) for (dx in -2..2) {
                setFunction(cx + dx, cy + dy, maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != 1)
            }
        }
        // Reserve format info areas (real bits are written after masking).
        drawFormatBits(::setFunction, size, 0)
        // Version info for v7+.
        if (version >= 7) {
            var rem = version
            repeat(12) { rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25) }
            val bits = (version shl 12) or rem
            for (i in 0 until 18) {
                val bit = ((bits ushr i) and 1) != 0
                val a = size - 11 + i % 3
                val b = i / 3
                setFunction(a, b, bit)
                setFunction(b, a, bit)
            }
        }

        // Place data bits in the zigzag pattern, applying mask 0.
        var bitIndex = 0
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (vert in 0 until size) {
                for (j in 0..1) {
                    val x = right - j
                    val upward = ((right + 1) and 2) == 0
                    val y = if (upward) size - 1 - vert else vert
                    if (!isFunction[y][x]) {
                        var dark = false
                        if (bitIndex < allCodewords.size * 8) {
                            dark = ((allCodewords[bitIndex ushr 3].toInt() ushr (7 - (bitIndex and 7))) and 1) != 0
                        }
                        if ((x + y) % 2 == 0) dark = !dark
                        modules[y][x] = dark
                        bitIndex++
                    }
                }
            }
            right -= 2
        }

        // Final format bits: EC level M (00) + mask 0.
        drawFormatBits(::setFunction, size, 0)
        return modules.map { row -> row.toList() }
    }

    private fun drawFormatBits(setFunction: (Int, Int, Boolean) -> Unit, size: Int, mask: Int) {
        val data = mask // EC level M is 00, so only the 3 mask bits remain.
        var rem = data
        repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
        val bits = ((data shl 10) or rem) xor 0x5412
        fun bit(i: Int) = ((bits ushr i) and 1) != 0

        for (i in 0..5) setFunction(8, i, bit(i))
        setFunction(8, 7, bit(6))
        setFunction(8, 8, bit(7))
        setFunction(7, 8, bit(8))
        for (i in 9..14) setFunction(14 - i, 8, bit(i))

        for (i in 0..7) setFunction(size - 1 - i, 8, bit(i))
        for (i in 8..14) setFunction(8, size - 15 + i, bit(i))
        setFunction(8, size - 8, true)
    }

    private fun chooseVersion(byteCount: Int): Int {
        for (version in 1..10) {
            val countBits = if (version <= 9) 8 else 16
            val neededBits = 4 + countBits + byteCount * 8
            if (neededBits <= dataCapacity(version) * 8) return version
        }
        error("QR payload terlalu panjang ($byteCount byte)")
    }

    private fun dataCapacity(version: Int): Int {
        val layout = BLOCKS_M[version - 1]
        return layout[1] * layout[2] + layout[3] * layout[4]
    }

    private fun buildDataCodewords(bytes: ByteArray, version: Int): IntArray {
        val capacity = dataCapacity(version)
        val bits = ArrayList<Boolean>(capacity * 8)
        fun appendBits(value: Int, length: Int) {
            for (i in length - 1 downTo 0) bits.add(((value ushr i) and 1) != 0)
        }
        appendBits(0b0100, 4) // byte mode
        appendBits(bytes.size, if (version <= 9) 8 else 16)
        for (b in bytes) appendBits(b.toInt() and 0xFF, 8)

        val capacityBits = capacity * 8
        repeat(minOf(4, capacityBits - bits.size)) { bits.add(false) }
        while (bits.size % 8 != 0) bits.add(false)

        val result = ArrayList<Int>(capacity)
        for (i in bits.indices step 8) {
            var value = 0
            for (j in 0..7) value = (value shl 1) or (if (bits[i + j]) 1 else 0)
            result.add(value)
        }
        var pad = 0xEC
        while (result.size < capacity) {
            result.add(pad)
            pad = if (pad == 0xEC) 0x11 else 0xEC
        }
        return result.toIntArray()
    }

    private fun addErrorCorrection(data: IntArray, version: Int): IntArray {
        val layout = BLOCKS_M[version - 1]
        val ecLength = layout[0]
        val g1Blocks = layout[1]
        val g1Data = layout[2]
        val g2Blocks = layout[3]
        val g2Data = layout[4]

        val dataBlocks = ArrayList<IntArray>()
        val eccBlocks = ArrayList<IntArray>()
        var offset = 0
        repeat(g1Blocks) {
            dataBlocks.add(data.copyOfRange(offset, offset + g1Data))
            offset += g1Data
        }
        repeat(g2Blocks) {
            dataBlocks.add(data.copyOfRange(offset, offset + g2Data))
            offset += g2Data
        }
        val divisor = rsDivisor(ecLength)
        for (block in dataBlocks) eccBlocks.add(rsRemainder(block, divisor))

        val result = ArrayList<Int>(data.size + ecLength * dataBlocks.size)
        val maxData = maxOf(g1Data, g2Data)
        for (i in 0 until maxData) {
            for (block in dataBlocks) if (i < block.size) result.add(block[i])
        }
        for (i in 0 until ecLength) {
            for (block in eccBlocks) result.add(block[i])
        }
        return result.toIntArray()
    }

    private fun gfMul(x: Int, y: Int): Int {
        var z = 0
        for (i in 7 downTo 0) {
            z = (z shl 1) xor ((z ushr 7) * 0x11D)
            z = z xor (((y ushr i) and 1) * x)
        }
        return z and 0xFF
    }

    private fun rsDivisor(degree: Int): IntArray {
        val result = IntArray(degree)
        result[degree - 1] = 1
        var root = 1
        for (i in 0 until degree) {
            for (j in 0 until degree) {
                result[j] = gfMul(result[j], root)
                if (j + 1 < degree) result[j] = result[j] xor result[j + 1]
            }
            root = gfMul(root, 0x02)
        }
        return result
    }

    private fun rsRemainder(data: IntArray, divisor: IntArray): IntArray {
        val result = IntArray(divisor.size)
        for (b in data) {
            val factor = b xor result[0]
            for (i in 0 until result.size - 1) result[i] = result[i + 1]
            result[result.size - 1] = 0
            for (i in divisor.indices) result[i] = result[i] xor gfMul(divisor[i], factor)
        }
        return result
    }
}

/** Draws [data] as a scannable QR code on a white tile. */
@Composable
fun QrCodeView(data: String, modifier: Modifier = Modifier, quietZone: Int = 4) {
    val matrix = remember(data, quietZone) {
        runCatching { QrCode.encode(data, quietZone) }.getOrNull()
    }
    Canvas(modifier) {
        drawRect(Color.White)
        val grid = matrix ?: return@Canvas
        val count = grid.size
        val cell = minOf(size.width, size.height) / count
        val offsetX = (size.width - cell * count) / 2f
        val offsetY = (size.height - cell * count) / 2f
        for (y in 0 until count) {
            for (x in 0 until count) {
                if (grid[y][x]) {
                    drawRect(
                        color = Color.Black,
                        topLeft = Offset(offsetX + x * cell, offsetY + y * cell),
                        size = Size(cell + 0.5f, cell + 0.5f),
                    )
                }
            }
        }
    }
}
