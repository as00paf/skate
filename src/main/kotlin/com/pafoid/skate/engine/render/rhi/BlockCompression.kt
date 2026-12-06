package com.pafoid.skate.engine.render.rhi

import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * CPU side of the COMPRESSED pixel formats (REN-56): both backends store them as BC3 (DXT5) blocks encoded here, so
 * OpenGL (`GL_COMPRESSED_RGBA_S3TC_DXT5_EXT`) and Vulkan (`VK_FORMAT_BC3_*_BLOCK`) sample identical texels. Block
 * compressed images cannot be mip-mapped by the GPU (no blits, no `glGenerateMipmap` guarantee), so the mip chain is
 * built here too ([downsample]), in linear light for sRGB data.
 *
 * Each 4x4 block is 16 bytes: an alpha block (two 8-bit endpoints, 3-bit indices into 8 interpolated values) then a
 * colour block (two RGB565 endpoints, 2-bit indices into 4 values). Colour endpoints are the extremes of the block
 * along its principal axis (so channels that run in opposite directions keep their contrast), inset by 1/16; good
 * enough for textures, fast enough for import.
 */
object BlockCompression {
    const val BLOCK_BYTES = 16

    /** Size in bytes of a [width] x [height] BC3 image (whole 4x4 blocks). */
    fun size(width: Int, height: Int): Int = blocks(width) * blocks(height) * BLOCK_BYTES

    private fun blocks(n: Int) = (n + 3) / 4

    /** Encodes tightly packed RGBA8 [rgba] of [width] x [height] (rows in upload order) into BC3 blocks. */
    fun encode(rgba: ByteArray, width: Int, height: Int): ByteArray {
        require(rgba.size >= width * height * 4) { "Need ${width * height * 4} RGBA bytes, got ${rgba.size}" }
        val out = ByteArray(size(width, height))
        val block = IntArray(64)
        var o = 0
        for (by in 0 until blocks(height)) for (bx in 0 until blocks(width)) {
            // Edge blocks repeat the last row/column: they never sample outside the image
            for (py in 0 until 4) for (px in 0 until 4) {
                val x = minOf(bx * 4 + px, width - 1)
                val y = minOf(by * 4 + py, height - 1)
                val src = (y * width + x) * 4
                for (c in 0 until 4) block[(py * 4 + px) * 4 + c] = rgba[src + c].toInt() and 0xFF
            }
            encodeAlpha(block, out, o)
            encodeColor(block, out, o + 8)
            o += BLOCK_BYTES
        }
        return out
    }

    private fun encodeAlpha(block: IntArray, out: ByteArray, o: Int) {
        var lo = 255
        var hi = 0
        for (p in 0 until 16) { val a = block[p * 4 + 3]; lo = minOf(lo, a); hi = maxOf(hi, a) }
        out[o] = hi.toByte()
        out[o + 1] = lo.toByte()
        var bits = 0L
        if (hi > lo) {
            // a0 > a1: codes 0 = a0, 1 = a1, 2..7 = (8 - c) / 7 * a0 + (c - 1) / 7 * a1
            val palette = IntArray(8) { c -> if (c == 0) hi else if (c == 1) lo else ((8 - c) * hi + (c - 1) * lo) / 7 }
            for (p in 0 until 16) bits = bits or (nearest(palette, block[p * 4 + 3]).toLong() shl (3 * p))
        }
        for (i in 0 until 6) out[o + 2 + i] = (bits ushr (8 * i)).toByte()
    }

    private fun nearest(palette: IntArray, value: Int): Int {
        var best = 0
        var bestError = Int.MAX_VALUE
        for (i in palette.indices) {
            val e = kotlin.math.abs(palette[i] - value)
            if (e < bestError) { bestError = e; best = i }
        }
        return best
    }

    private fun encodeColor(block: IntArray, out: ByteArray, o: Int) {
        val (min, max) = colorEndpoints(block)
        var c0 = rgb565(max)
        var c1 = rgb565(min)
        var indices = 0
        if (c0 != c1) {
            if (c0 < c1) { val t = c0; c0 = c1; c1 = t } // c0 > c1: the four-colour mode
            val e0 = expand(c0)
            val e1 = expand(c1)
            val palette = arrayOf(e0, e1, IntArray(3) { (2 * e0[it] + e1[it]) / 3 }, IntArray(3) { (e0[it] + 2 * e1[it]) / 3 })
            for (p in 0 until 16) {
                var best = 0
                var bestError = Int.MAX_VALUE
                for (i in 0 until 4) {
                    var e = 0
                    for (c in 0 until 3) { val d = palette[i][c] - block[p * 4 + c]; e += d * d }
                    if (e < bestError) { bestError = e; best = i }
                }
                indices = indices or (best shl (2 * p))
            }
        }
        out[o] = c0.toByte(); out[o + 1] = (c0 shr 8).toByte()
        out[o + 2] = c1.toByte(); out[o + 3] = (c1 shr 8).toByte()
        for (i in 0 until 4) out[o + 4 + i] = (indices ushr (8 * i)).toByte()
    }

    /** The two block colours at the ends of the principal axis, inset by 1/16 of their distance. */
    private fun colorEndpoints(block: IntArray): Pair<IntArray, IntArray> {
        val mean = FloatArray(3)
        for (p in 0 until 16) for (c in 0 until 3) mean[c] += block[p * 4 + c] / 16f
        val cov = FloatArray(9)
        for (p in 0 until 16) for (i in 0 until 3) for (j in 0 until 3) {
            cov[i * 3 + j] += (block[p * 4 + i] - mean[i]) * (block[p * 4 + j] - mean[j])
        }
        // Power iteration converges to the axis of largest spread. It starts from the covariance row of the channel
        // that varies most: a fixed start such as (1, 1, 1) is orthogonal to red-up/blue-down blocks and never moves.
        val widest = (0 until 3).maxBy { cov[it * 3 + it] }
        var axis = if (cov[widest * 3 + widest] > 0f) FloatArray(3) { cov[widest * 3 + it] } else floatArrayOf(1f, 1f, 1f)
        repeat(8) {
            val next = FloatArray(3) { i -> cov[i * 3] * axis[0] + cov[i * 3 + 1] * axis[1] + cov[i * 3 + 2] * axis[2] }
            val length = kotlin.math.sqrt(next[0] * next[0] + next[1] * next[1] + next[2] * next[2])
            if (length < 1e-6f) return@repeat
            axis = FloatArray(3) { next[it] / length }
        }
        var lo = Float.MAX_VALUE
        var hi = -Float.MAX_VALUE
        for (p in 0 until 16) {
            val t = (0 until 3).sumOf { ((block[p * 4 + it] - mean[it]) * axis[it]).toDouble() }.toFloat()
            lo = minOf(lo, t); hi = maxOf(hi, t)
        }
        val inset = (hi - lo) / 16f
        fun at(t: Float) = IntArray(3) { (mean[it] + axis[it] * t).roundToInt().coerceIn(0, 255) }
        return at(lo + inset) to at(hi - inset)
    }

    private fun rgb565(c: IntArray) = ((c[0] * 31 + 127) / 255 shl 11) or ((c[1] * 63 + 127) / 255 shl 5) or ((c[2] * 31 + 127) / 255)

    private fun expand(c: Int): IntArray {
        val r = c shr 11 and 31
        val g = c shr 5 and 63
        val b = c and 31
        return intArrayOf(r shl 3 or (r shr 2), g shl 2 or (g shr 4), b shl 3 or (b shr 2))
    }

    /** Decodes BC3 [blocks] to RGBA8 (tests: what the GPU samples). */
    fun decode(blocks: ByteArray, width: Int, height: Int): ByteArray {
        val out = ByteArray(width * height * 4)
        var o = 0
        for (by in 0 until blocks(height)) for (bx in 0 until blocks(width)) {
            val a0 = blocks[o].toInt() and 0xFF
            val a1 = blocks[o + 1].toInt() and 0xFF
            var abits = 0L
            for (i in 0 until 6) abits = abits or ((blocks[o + 2 + i].toLong() and 0xFF) shl (8 * i))
            val alphas = IntArray(8) { c ->
                when {
                    c == 0 -> a0
                    c == 1 -> a1
                    a0 > a1 -> ((8 - c) * a0 + (c - 1) * a1) / 7
                    c < 6 -> ((6 - c) * a0 + (c - 1) * a1) / 5
                    c == 6 -> 0
                    else -> 255
                }
            }
            val c0 = (blocks[o + 8].toInt() and 0xFF) or ((blocks[o + 9].toInt() and 0xFF) shl 8)
            val c1 = (blocks[o + 10].toInt() and 0xFF) or ((blocks[o + 11].toInt() and 0xFF) shl 8)
            var cbits = 0
            for (i in 0 until 4) cbits = cbits or ((blocks[o + 12 + i].toInt() and 0xFF) shl (8 * i))
            val e0 = expand(c0)
            val e1 = expand(c1)
            val palette = arrayOf(e0, e1, IntArray(3) { (2 * e0[it] + e1[it]) / 3 }, IntArray(3) { (e0[it] + 2 * e1[it]) / 3 })
            for (p in 0 until 16) {
                val x = bx * 4 + p % 4
                val y = by * 4 + p / 4
                if (x >= width || y >= height) continue
                val d = (y * width + x) * 4
                val color = palette[cbits ushr (2 * p) and 3]
                for (c in 0 until 3) out[d + c] = color[c].toByte()
                out[d + 3] = alphas[(abits ushr (3 * p) and 7).toInt()].toByte()
            }
            o += BLOCK_BYTES
        }
        return out
    }

    private val toLinear = FloatArray(256) { srgbToLinear(it / 255f) }

    private fun srgbToLinear(c: Float) = if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)

    private fun linearToSrgb(c: Float) = if (c <= 0.0031308f) c * 12.92f else 1.055f * c.pow(1f / 2.4f) - 0.055f

    /**
     * The next mip level of RGBA8 [rgba] ([width] x [height]): a 2x2 box filter (one source texel along a side of 1).
     * [srgb] averages the colour channels in linear light, as GPUs filter sRGB textures; alpha is always linear.
     */
    fun downsample(rgba: ByteArray, width: Int, height: Int, srgb: Boolean): ByteArray {
        val w = maxOf(1, width / 2)
        val h = maxOf(1, height / 2)
        val out = ByteArray(w * h * 4)
        for (y in 0 until h) for (x in 0 until w) {
            for (c in 0 until 4) {
                var sum = 0f
                var n = 0
                for (dy in 0 until (if (height > 1) 2 else 1)) for (dx in 0 until (if (width > 1) 2 else 1)) {
                    val v = rgba[((y * 2 + dy) * width + (x * 2 + dx)) * 4 + c].toInt() and 0xFF
                    sum += if (srgb && c < 3) toLinear[v] else v / 255f
                    n++
                }
                val mean = sum / n
                val encoded = if (srgb && c < 3) linearToSrgb(mean) else mean
                out[(y * w + x) * 4 + c] = (encoded * 255f).roundToInt().coerceIn(0, 255).toByte()
            }
        }
        return out
    }
}
