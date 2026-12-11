package com.pafoid.skate.engine.assets.cooked

import java.io.IOException
import kotlin.math.roundToInt

/**
 * ETC2 4x4 blocks (AST-76), in pure Kotlin, for GL ES 3.0 GPUs without ASTC: RGB8 (8 bytes a block) and RGBA8 (an EAC
 * alpha block, then an RGB8 block; 16 bytes). [encode] writes the individual, differential and planar colour modes,
 * whichever fits the block best, and EAC alpha. [decode] is the desktop fallback: it reads those modes and refuses T
 * and H blocks, which the encoder never writes. Block texels are numbered column first (texel = x * 4 + y), as in the
 * spec; a block is one big-endian 64-bit word.
 */
object Etc2 {
    const val BLOCK = 4
    const val RGB_BLOCK_BYTES = 8
    const val RGBA_BLOCK_BYTES = 16

    /** ETC1/ETC2 intensity modifiers, by table codeword: index 0..3 = +a, +b, -a, -b. */
    private val INTENSITY = arrayOf(
        intArrayOf(2, 8, -2, -8), intArrayOf(5, 17, -5, -17), intArrayOf(9, 29, -9, -29), intArrayOf(13, 42, -13, -42),
        intArrayOf(18, 60, -18, -60), intArrayOf(24, 80, -24, -80), intArrayOf(33, 106, -33, -106), intArrayOf(47, 183, -47, -183),
    )

    /** EAC alpha modifiers, by table index. */
    private val EAC = arrayOf(
        intArrayOf(-3, -6, -9, -15, 2, 5, 8, 14), intArrayOf(-3, -7, -10, -13, 2, 6, 9, 12),
        intArrayOf(-2, -5, -8, -13, 1, 4, 7, 12), intArrayOf(-2, -4, -6, -13, 1, 3, 5, 12),
        intArrayOf(-3, -6, -8, -12, 2, 5, 7, 11), intArrayOf(-3, -7, -9, -11, 2, 6, 8, 10),
        intArrayOf(-4, -7, -8, -11, 3, 6, 7, 10), intArrayOf(-3, -5, -8, -11, 2, 4, 7, 10),
        intArrayOf(-2, -6, -8, -10, 1, 5, 7, 9), intArrayOf(-2, -5, -8, -10, 1, 4, 7, 9),
        intArrayOf(-2, -4, -8, -10, 1, 3, 7, 9), intArrayOf(-2, -5, -7, -10, 1, 4, 6, 9),
        intArrayOf(-3, -4, -7, -10, 2, 3, 6, 9), intArrayOf(-1, -2, -3, -10, 0, 1, 2, 9),
        intArrayOf(-4, -6, -8, -9, 3, 5, 7, 8), intArrayOf(-3, -5, -7, -9, 2, 4, 6, 8),
    )

    fun blocks(width: Int, height: Int): Int = ((width + BLOCK - 1) / BLOCK) * ((height + BLOCK - 1) / BLOCK)

    fun blockBytes(alpha: Boolean): Int = if (alpha) RGBA_BLOCK_BYTES else RGB_BLOCK_BYTES

    /** True when any texel of [rgba] is not fully opaque: the texture then needs RGBA8 (EAC alpha). */
    fun hasAlpha(rgba: ByteArray, width: Int, height: Int): Boolean {
        for (i in 0 until width * height) if (rgba[i * 4 + 3] != 0xFF.toByte()) return true
        return false
    }

    /** [rgba] ([width] x [height], 4 bytes per texel, rows top first) as ETC2 blocks, row by row: RGBA8 when [alpha], else RGB8. */
    fun encode(rgba: ByteArray, width: Int, height: Int, alpha: Boolean): ByteArray {
        require(width > 0 && height > 0 && rgba.size >= width * height * 4) { "bad image $width x $height" }
        val bx = (width + BLOCK - 1) / BLOCK
        val by = (height + BLOCK - 1) / BLOCK
        val size = blockBytes(alpha)
        val out = ByteArray(bx * by * size)
        val texels = Array(16) { IntArray(4) }
        for (y in 0 until by) for (x in 0 until bx) {
            for (t in 0 until 16) {
                val px = minOf(x * BLOCK + t / BLOCK, width - 1)
                val py = minOf(y * BLOCK + t % BLOCK, height - 1)
                val i = (py * width + px) * 4
                for (c in 0 until 4) texels[t][c] = rgba[i + c].toInt() and 0xFF
            }
            var at = (y * bx + x) * size
            if (alpha) { putWord(out, at, encodeAlpha(texels)); at += 8 }
            putWord(out, at, encodeColor(texels))
        }
        return out
    }

    /** ETC2 [blocks] of a [width] x [height] image as RGBA8, rows top first. An [IOException] for a T or H block. */
    fun decode(blocks: ByteArray, width: Int, height: Int, alpha: Boolean): ByteArray {
        val bx = (width + BLOCK - 1) / BLOCK
        val by = (height + BLOCK - 1) / BLOCK
        val size = blockBytes(alpha)
        if (blocks.size < bx * by * size) throw IOException("ETC2 data too short for $width x $height")
        val out = ByteArray(width * height * 4)
        val texels = Array(16) { IntArray(4) }
        for (y in 0 until by) for (x in 0 until bx) {
            var at = (y * bx + x) * size
            if (alpha) {
                decodeAlpha(word(blocks, at), texels); at += 8
            } else {
                for (t in texels) t[3] = 255
            }
            decodeColor(word(blocks, at), texels)
            for (t in 0 until 16) {
                val px = x * BLOCK + t / BLOCK
                val py = y * BLOCK + t % BLOCK
                if (px >= width || py >= height) continue
                val i = (py * width + px) * 4
                for (c in 0 until 4) out[i + c] = texels[t][c].toByte()
            }
        }
        return out
    }

    // --- colour -----------------------------------------------------------------------------------------------------

    /** The best of the individual, differential (both flips) and planar encodings of the block's RGB. */
    private fun encodeColor(texels: Array<IntArray>): Long {
        var best = encodePlanar(texels)
        var bestError = colorError(best, texels)
        for (flip in 0..1) for (differential in booleanArrayOf(true, false)) {
            val block = encodeSubblocks(texels, flip, differential) ?: continue
            val error = colorError(block, texels)
            if (error < bestError) { best = block; bestError = error }
        }
        return best
    }

    private fun colorError(block: Long, texels: Array<IntArray>): Long {
        val decoded = Array(16) { IntArray(4) }
        decodeColor(block, decoded)
        var total = 0L
        for (t in 0 until 16) for (c in 0 until 3) { val d = (decoded[t][c] - texels[t][c]).toLong(); total += d * d }
        return total
    }

    /** Whether texel [t] is in the second subblock: the right half (flip 0) or the bottom half (flip 1). */
    private fun inSecond(t: Int, flip: Int): Boolean = if (flip == 0) t / BLOCK >= 2 else t % BLOCK >= 2

    /** Individual (4-bit bases) or differential (5-bit base and 3-bit delta) mode; null when the delta does not fit. */
    private fun encodeSubblocks(texels: Array<IntArray>, flip: Int, differential: Boolean): Long? {
        val bits = if (differential) 5 else 4
        val max = (1 shl bits) - 1
        val bases = Array(2) { sub ->
            val mean = DoubleArray(3)
            for (t in 0 until 16) if (inSecond(t, flip) == (sub == 1)) for (c in 0 until 3) mean[c] += texels[t][c] / 8.0
            IntArray(3) { (mean[it] * max / 255.0).roundToInt().coerceIn(0, max) }
        }
        if (differential && (0 until 3).any { bases[1][it] - bases[0][it] !in -4..3 }) return null
        var word = 0L
        if (differential) {
            for (c in 0 until 3) {
                word = setBits(word, 59 - c * 8, 5, bases[0][c].toLong())
                word = setBits(word, 56 - c * 8, 3, ((bases[1][c] - bases[0][c]) and 7).toLong())
            }
        } else {
            for (c in 0 until 3) {
                word = setBits(word, 60 - c * 8, 4, bases[0][c].toLong())
                word = setBits(word, 56 - c * 8, 4, bases[1][c].toLong())
            }
        }
        word = setBits(word, 33, 1, if (differential) 1 else 0)
        word = setBits(word, 32, 1, flip.toLong())
        for (sub in 0..1) {
            val base = IntArray(3) { expand(bases[sub][it], bits) }
            var bestTable = 0
            var bestError = Long.MAX_VALUE
            var bestIndices = IntArray(16)
            for (table in 0 until 8) {
                val indices = IntArray(16)
                var error = 0L
                for (t in 0 until 16) {
                    if (inSecond(t, flip) != (sub == 1)) continue
                    var texelBest = Long.MAX_VALUE
                    for (i in 0 until 4) {
                        var d = 0L
                        for (c in 0 until 3) { val v = (clamp(base[c] + INTENSITY[table][i]) - texels[t][c]).toLong(); d += v * v }
                        if (d < texelBest) { texelBest = d; indices[t] = i }
                    }
                    error += texelBest
                }
                if (error < bestError) { bestError = error; bestTable = table; bestIndices = indices }
            }
            word = setBits(word, if (sub == 0) 37 else 34, 3, bestTable.toLong())
            for (t in 0 until 16) {
                if (inSecond(t, flip) != (sub == 1)) continue
                word = setBits(word, t + 16, 1, (bestIndices[t] shr 1).toLong())
                word = setBits(word, t, 1, (bestIndices[t] and 1).toLong())
            }
        }
        return word
    }

    /** Planar mode: a least-squares plane through each channel, colours O, H (x = 4) and V (y = 4). */
    private fun encodePlanar(texels: Array<IntArray>): Long {
        val o = IntArray(3)
        val h = IntArray(3)
        val v = IntArray(3)
        for (c in 0 until 3) {
            val max = if (c == 1) 127 else 63
            var mean = 0.0; var sx = 0.0; var sy = 0.0
            for (t in 0 until 16) mean += texels[t][c] / 16.0
            for (t in 0 until 16) {
                sx += (t / BLOCK - 1.5) * (texels[t][c] - mean)
                sy += (t % BLOCK - 1.5) * (texels[t][c] - mean)
            }
            val gx = sx / 20.0
            val gy = sy / 20.0
            val a = mean - 1.5 * gx - 1.5 * gy
            fun quantize(value: Double) = (value * max / 255.0).roundToInt().coerceIn(0, max)
            o[c] = quantize(a); h[c] = quantize(a + 4 * gx); v[c] = quantize(a + 4 * gy)
        }
        var w = 0L
        w = setBits(w, 57, 6, o[0].toLong())
        w = setBits(w, 56, 1, (o[1] shr 6).toLong())
        w = setBits(w, 49, 6, (o[1] and 0x3F).toLong())
        w = setBits(w, 48, 1, (o[2] shr 5).toLong())
        w = setBits(w, 43, 2, ((o[2] shr 3) and 3).toLong())
        w = setBits(w, 39, 3, (o[2] and 7).toLong())
        w = setBits(w, 34, 5, (h[0] shr 1).toLong())
        w = setBits(w, 33, 1, 1)
        w = setBits(w, 32, 1, (h[0] and 1).toLong())
        w = setBits(w, 25, 7, h[1].toLong())
        w = setBits(w, 19, 6, h[2].toLong())
        w = setBits(w, 13, 6, v[0].toLong())
        w = setBits(w, 6, 7, v[1].toLong())
        w = setBits(w, 0, 6, v[2].toLong())
        // The free bits make the differential red and green fit and blue overflow, which is what selects planar mode.
        if (bits(w, 59, 4) + signed3(bits(w, 56, 3)) < 0) w = setBits(w, 63, 1, 1)
        if (bits(w, 51, 4) + signed3(bits(w, 48, 3)) < 0) w = setBits(w, 55, 1, 1)
        w = if (bits(w, 43, 2) + bits(w, 40, 2) < 4) setBits(w, 42, 1, 1) else setBits(w, 45, 3, 7)
        return w
    }

    private fun decodeColor(w: Long, texels: Array<IntArray>) {
        if (bits(w, 33, 1) == 0) {
            val b0 = IntArray(3) { expand(bits(w, 60 - it * 8, 4), 4) }
            val b1 = IntArray(3) { expand(bits(w, 56 - it * 8, 4), 4) }
            decodeSubblocks(w, b0, b1, texels)
            return
        }
        val r = bits(w, 59, 5) + signed3(bits(w, 56, 3))
        val g = bits(w, 51, 5) + signed3(bits(w, 48, 3))
        val b = bits(w, 43, 5) + signed3(bits(w, 40, 3))
        if (r !in 0..31 || g !in 0..31) throw IOException("ETC2 ${if (r !in 0..31) "T" else "H"} mode block not read by the desktop fallback")
        if (b !in 0..31) {
            decodePlanar(w, texels)
            return
        }
        val b0 = IntArray(3) { expand(bits(w, 59 - it * 8, 5), 5) }
        val b1 = intArrayOf(expand(r, 5), expand(g, 5), expand(b, 5))
        decodeSubblocks(w, b0, b1, texels)
    }

    private fun decodeSubblocks(w: Long, b0: IntArray, b1: IntArray, texels: Array<IntArray>) {
        val flip = bits(w, 32, 1)
        val tables = intArrayOf(bits(w, 37, 3), bits(w, 34, 3))
        for (t in 0 until 16) {
            val sub = if (inSecond(t, flip)) 1 else 0
            val base = if (sub == 0) b0 else b1
            val modifier = INTENSITY[tables[sub]][(bits(w, t + 16, 1) shl 1) or bits(w, t, 1)]
            for (c in 0 until 3) texels[t][c] = clamp(base[c] + modifier)
        }
    }

    private fun decodePlanar(w: Long, texels: Array<IntArray>) {
        val o = intArrayOf(
            bits(w, 57, 6),
            (bits(w, 56, 1) shl 6) or bits(w, 49, 6),
            (bits(w, 48, 1) shl 5) or (bits(w, 43, 2) shl 3) or bits(w, 39, 3),
        )
        val h = intArrayOf((bits(w, 34, 5) shl 1) or bits(w, 32, 1), bits(w, 25, 7), bits(w, 19, 6))
        val v = intArrayOf(bits(w, 13, 6), bits(w, 6, 7), bits(w, 0, 6))
        for (c in 0 until 3) {
            val n = if (c == 1) 7 else 6
            val co = expand(o[c], n); val ch = expand(h[c], n); val cv = expand(v[c], n)
            for (t in 0 until 16) {
                val x = t / BLOCK
                val y = t % BLOCK
                texels[t][c] = clamp((x * (ch - co) + y * (cv - co) + 4 * co + 2) shr 2)
            }
        }
    }

    // --- EAC alpha --------------------------------------------------------------------------------------------------

    private fun encodeAlpha(texels: Array<IntArray>): Long {
        var lo = 255; var hi = 0
        for (t in texels) { lo = minOf(lo, t[3]); hi = maxOf(hi, t[3]) }
        // A constant block: table 13 holds a zero modifier (index 4), so the base is exact.
        if (lo == hi) return eacWord(lo, 1, 13, IntArray(16) { 4 })
        var best = 0L
        var bestError = Long.MAX_VALUE
        for (table in 0 until 16) {
            val mods = EAC[table]
            val span = mods.max() - mods.min()
            val estimate = ((hi - lo).toDouble() / span).roundToInt()
            for (m in (estimate - 1)..(estimate + 1)) {
                if (m !in 1..15) continue
                val base = ((lo + hi) / 2.0 - (mods.max() + mods.min()) * m / 2.0).roundToInt().coerceIn(0, 255)
                val indices = IntArray(16)
                var error = 0L
                for (t in 0 until 16) {
                    var texelBest = Long.MAX_VALUE
                    for (i in 0 until 8) {
                        val d = (clamp(base + mods[i] * m) - texels[t][3]).toLong()
                        if (d * d < texelBest) { texelBest = d * d; indices[t] = i }
                    }
                    error += texelBest
                }
                if (error < bestError) { bestError = error; best = eacWord(base, m, table, indices) }
            }
        }
        return best
    }

    private fun eacWord(base: Int, multiplier: Int, table: Int, indices: IntArray): Long {
        var w = 0L
        w = setBits(w, 56, 8, base.toLong())
        w = setBits(w, 52, 4, multiplier.toLong())
        w = setBits(w, 48, 4, table.toLong())
        for (t in 0 until 16) w = setBits(w, 45 - 3 * t, 3, indices[t].toLong())
        return w
    }

    private fun decodeAlpha(w: Long, texels: Array<IntArray>) {
        val base = bits(w, 56, 8)
        val multiplier = bits(w, 52, 4)
        val mods = EAC[bits(w, 48, 4)]
        for (t in 0 until 16) texels[t][3] = clamp(base + mods[bits(w, 45 - 3 * t, 3)] * multiplier)
    }

    // --- bits -------------------------------------------------------------------------------------------------------

    private fun expand(value: Int, bits: Int): Int = when (bits) {
        4 -> (value shl 4) or value
        5 -> (value shl 3) or (value shr 2)
        6 -> (value shl 2) or (value shr 4)
        7 -> (value shl 1) or (value shr 6)
        else -> error("$bits-bit colour")
    }

    private fun signed3(v: Int): Int = if (v >= 4) v - 8 else v

    private fun clamp(v: Int): Int = v.coerceIn(0, 255)

    private fun bits(w: Long, at: Int, count: Int): Int = ((w ushr at) and ((1L shl count) - 1)).toInt()

    private fun setBits(w: Long, at: Int, count: Int, value: Long): Long {
        val mask = ((1L shl count) - 1) shl at
        return (w and mask.inv()) or ((value shl at) and mask)
    }

    private fun word(data: ByteArray, at: Int): Long {
        var w = 0L
        for (i in 0 until 8) w = (w shl 8) or (data[at + i].toLong() and 0xFF)
        return w
    }

    private fun putWord(out: ByteArray, at: Int, w: Long) {
        for (i in 0 until 8) out[at + i] = (w ushr (56 - 8 * i)).toByte()
    }
}
