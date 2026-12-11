package com.pafoid.skate.engine.assets.cooked

import java.io.IOException
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * ASTC LDR 4x4 blocks (AST-73, TLG-12 §6 slice 8), in pure Kotlin. [encode] writes two block layouts, both one
 * partition with 8-bit endpoint values and a 4x4 weight grid, so every value is a plain bit field (no trits or quints):
 * opaque blocks use colour endpoint mode 8 (direct RGB) with 3-bit weights (block mode 0x053), others mode 12 (direct
 * RGBA) with 2-bit weights (0x042). Any ASTC decoder (a GL ES GPU) reads them. [decode] is the desktop fallback, whose
 * GPUs lack ASTC: it reads those layouts and void-extent (constant colour) blocks, and refuses others.
 */
object Astc {
    const val BLOCK = 4
    const val BLOCK_BYTES = 16

    private const val ENDPOINTS_AT = 17

    /** A block layout: its block mode, colour endpoint mode, channel count and unquantized weights. */
    private class Layout(val blockMode: Int, val cem: Int, val channels: Int, val weights: IntArray) {
        val weightBits = Integer.numberOfTrailingZeros(weights.size)
        val maxWeight = weights.size - 1
    }

    private val RGB = Layout(0x053, 8, 3, intArrayOf(0, 9, 18, 27, 37, 46, 55, 64))
    private val RGBA = Layout(0x042, 12, 4, intArrayOf(0, 21, 43, 64))

    fun blocks(width: Int, height: Int): Int = ((width + BLOCK - 1) / BLOCK) * ((height + BLOCK - 1) / BLOCK)

    /** [rgba] ([width] x [height], 4 bytes per texel, rows top first) as ASTC 4x4 blocks, row by row. */
    fun encode(rgba: ByteArray, width: Int, height: Int): ByteArray {
        require(width > 0 && height > 0 && rgba.size >= width * height * 4) { "bad image $width x $height" }
        val bx = (width + BLOCK - 1) / BLOCK
        val by = (height + BLOCK - 1) / BLOCK
        val out = ByteArray(bx * by * BLOCK_BYTES)
        val texels = Array(16) { IntArray(4) }
        for (y in 0 until by) for (x in 0 until bx) {
            for (t in 0 until 16) {
                val px = minOf(x * BLOCK + t % BLOCK, width - 1)
                val py = minOf(y * BLOCK + t / BLOCK, height - 1)
                val i = (py * width + px) * 4
                for (c in 0 until 4) texels[t][c] = rgba[i + c].toInt() and 0xFF
            }
            encodeBlock(texels, out, (y * bx + x) * BLOCK_BYTES)
        }
        return out
    }

    /** ASTC 4x4 [blocks] of a [width] x [height] image as RGBA8, rows top first. An [IOException] for a layout it does not read. */
    fun decode(blocks: ByteArray, width: Int, height: Int): ByteArray {
        val bx = (width + BLOCK - 1) / BLOCK
        val by = (height + BLOCK - 1) / BLOCK
        if (blocks.size < bx * by * BLOCK_BYTES) throw IOException("ASTC data too short for $width x $height")
        val out = ByteArray(width * height * 4)
        val texels = Array(16) { IntArray(4) }
        for (y in 0 until by) for (x in 0 until bx) {
            decodeBlock(blocks, (y * bx + x) * BLOCK_BYTES, texels)
            for (t in 0 until 16) {
                val px = x * BLOCK + t % BLOCK
                val py = y * BLOCK + t / BLOCK
                if (px >= width || py >= height) continue
                val i = (py * width + px) * 4
                for (c in 0 until 4) out[i + c] = texels[t][c].toByte()
            }
        }
        return out
    }

    private fun encodeBlock(texels: Array<IntArray>, out: ByteArray, at: Int) {
        val layout = if (texels.all { it[3] == 255 }) RGB else RGBA
        val (e0, e1) = endpoints(texels)
        if (layout === RGB) { e0[3] = 255; e1[3] = 255 }
        var weights = IntArray(16)
        var error = assign(layout, texels, e0, e1, weights)
        // Least-squares passes on the endpoints for the chosen weights.
        repeat(2) {
            refine(layout, texels, weights)?.let { (r0, r1) ->
                if (layout === RGB) { r0[3] = 255; r1[3] = 255 }
                val w = IntArray(16)
                val e = assign(layout, texels, r0, r1, w)
                if (e < error) { r0.copyInto(e0); r1.copyInto(e1); weights = w; error = e }
            }
        }
        // Mode 12 swaps the endpoints and blue-contracts them when the second one's RGB sum is the smaller.
        var lo = e0
        var hi = e1
        if (hi[0] + hi[1] + hi[2] < lo[0] + lo[1] + lo[2]) {
            lo = e1; hi = e0
            for (i in 0 until 16) weights[i] = layout.maxWeight - weights[i]
        }
        writeBits(out, at, 0, 11, layout.blockMode)
        writeBits(out, at, 11, 2, 0)
        writeBits(out, at, 13, 4, layout.cem)
        for (c in 0 until layout.channels) {
            writeBits(out, at, ENDPOINTS_AT + c * 16, 8, lo[c])
            writeBits(out, at, ENDPOINTS_AT + c * 16 + 8, 8, hi[c])
        }
        // Weights fill the block from its top bit down, each value's low bit first.
        val bits = layout.weightBits
        for (i in 0 until 16) for (b in 0 until bits) writeBits(out, at, 127 - bits * i - b, 1, (weights[i] shr b) and 1)
    }

    /** The extremes of the block along its principal axis. */
    private fun endpoints(texels: Array<IntArray>): Pair<IntArray, IntArray> {
        val mean = DoubleArray(4)
        for (t in texels) for (c in 0 until 4) mean[c] += t[c] / 16.0
        val cov = Array(4) { DoubleArray(4) }
        for (t in texels) for (i in 0 until 4) for (j in 0 until 4) cov[i][j] += (t[i] - mean[i]) * (t[j] - mean[j])
        var axis = doubleArrayOf(1.0, 1.0, 1.0, 1.0)
        repeat(8) {
            val next = DoubleArray(4) { i -> (0 until 4).sumOf { j -> cov[i][j] * axis[j] } }
            val len = sqrt(next.sumOf { it * it })
            if (len < 1e-9) return IntArray(4) { clamp(mean[it]) } to IntArray(4) { clamp(mean[it]) }
            axis = DoubleArray(4) { next[it] / len }
        }
        var min = Double.MAX_VALUE
        var max = -Double.MAX_VALUE
        for (t in texels) {
            val p = (0 until 4).sumOf { (t[it] - mean[it]) * axis[it] }
            if (p < min) min = p
            if (p > max) max = p
        }
        return IntArray(4) { clamp(mean[it] + axis[it] * min) } to IntArray(4) { clamp(mean[it] + axis[it] * max) }
    }

    /** Least-squares endpoints for fixed [weights]; null when every texel has the same weight. */
    private fun refine(layout: Layout, texels: Array<IntArray>, weights: IntArray): Pair<IntArray, IntArray>? {
        var aa = 0.0; var ab = 0.0; var bb = 0.0
        val ax = DoubleArray(4); val bx = DoubleArray(4)
        for (i in 0 until 16) {
            val w = layout.weights[weights[i]] / 64.0
            val a = 1 - w
            aa += a * a; ab += a * w; bb += w * w
            for (c in 0 until 4) { ax[c] += a * texels[i][c]; bx[c] += w * texels[i][c] }
        }
        val det = aa * bb - ab * ab
        if (abs(det) < 1e-9) return null
        return IntArray(4) { clamp((ax[it] * bb - bx[it] * ab) / det) } to IntArray(4) { clamp((bx[it] * aa - ax[it] * ab) / det) }
    }

    /** Picks each texel's closest weight; the total squared error. */
    private fun assign(layout: Layout, texels: Array<IntArray>, e0: IntArray, e1: IntArray, weights: IntArray): Long {
        val palette = Array(layout.weights.size) { w -> IntArray(4) { c -> interpolate(e0[c], e1[c], layout.weights[w]) } }
        var total = 0L
        for (i in 0 until 16) {
            var best = Long.MAX_VALUE
            for (w in palette.indices) {
                var d = 0L
                for (c in 0 until 4) { val v = (texels[i][c] - palette[w][c]).toLong(); d += v * v }
                if (d < best) { best = d; weights[i] = w }
            }
            total += best
        }
        return total
    }

    private fun decodeBlock(data: ByteArray, at: Int, texels: Array<IntArray>) {
        if (readBits(data, at, 0, 9) == 0x1FC) {
            // Void extent: one RGBA colour as four 16-bit UNORM values in the top half.
            val rgba = IntArray(4) { readBits(data, at, 64 + 16 * it, 16) shr 8 }
            for (t in texels) rgba.copyInto(t)
            return
        }
        val mode = readBits(data, at, 0, 11)
        val partitions = readBits(data, at, 11, 2) + 1
        val cem = readBits(data, at, 13, 4)
        val layout = listOf(RGB, RGBA).firstOrNull { it.blockMode == mode && it.cem == cem }
        if (layout == null || partitions != 1) {
            throw IOException("ASTC block layout not read by the desktop fallback (mode $mode, $partitions partitions, endpoint mode $cem)")
        }
        val v = IntArray(8) { if (it < 2 * layout.channels) readBits(data, at, ENDPOINTS_AT + it * 8, 8) else 255 }
        val e0: IntArray
        val e1: IntArray
        if (v[1] + v[3] + v[5] >= v[0] + v[2] + v[4]) {
            e0 = intArrayOf(v[0], v[2], v[4], v[6]); e1 = intArrayOf(v[1], v[3], v[5], v[7])
        } else {
            e0 = blueContract(v[1], v[3], v[5], v[7]); e1 = blueContract(v[0], v[2], v[4], v[6])
        }
        val bits = layout.weightBits
        for (i in 0 until 16) {
            var q = 0
            for (b in 0 until bits) q = q or (readBits(data, at, 127 - bits * i - b, 1) shl b)
            val w = layout.weights[q]
            for (c in 0 until 4) texels[i][c] = interpolate(e0[c], e1[c], w)
        }
    }

    private fun blueContract(r: Int, g: Int, b: Int, a: Int) = intArrayOf((r + b) shr 1, (g + b) shr 1, b, a)

    /** The LDR interpolation: endpoints widened to 16 bits, weighted in 64ths, back to 8 bits. */
    private fun interpolate(a: Int, b: Int, w: Int): Int {
        val c = ((a * 257) * (64 - w) + (b * 257) * w + 32) shr 6
        return (c * 255 + 32767) / 65535
    }

    private fun clamp(v: Double): Int = v.roundToInt().coerceIn(0, 255)

    private fun writeBits(out: ByteArray, at: Int, bit: Int, count: Int, value: Int) {
        for (i in 0 until count) {
            val b = bit + i
            val mask = 1 shl (b and 7)
            val index = at + (b shr 3)
            out[index] = if ((value shr i) and 1 != 0) (out[index].toInt() or mask).toByte() else (out[index].toInt() and mask.inv()).toByte()
        }
    }

    private fun readBits(data: ByteArray, at: Int, bit: Int, count: Int): Int {
        var v = 0
        for (i in 0 until count) {
            val b = bit + i
            if ((data[at + (b shr 3)].toInt() shr (b and 7)) and 1 != 0) v = v or (1 shl i)
        }
        return v
    }
}
