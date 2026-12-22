package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.render.clouds.TilingNoise.perlinFbm2
import com.pafoid.skate.engine.render.clouds.TilingNoise.perlinFbm3
import com.pafoid.skate.engine.render.clouds.TilingNoise.worleyFbm2
import com.pafoid.skate.engine.render.clouds.TilingNoise.worleyFbm3
import java.util.stream.IntStream

/**
 * Tiling cloud noise, deterministic from a seed: every texture wraps seamlessly at its borders. Pure CPU code; run it
 * off the main thread (it takes up to a few hundred milliseconds at the full sizes).
 *
 * Every output is RGBA8, rows bottom to top, slices front to back (the upload order of the RHI).
 */
object CloudNoise {
    const val WEATHER_SIZE = 512
    const val FLAT_DETAIL_SIZE = 256
    const val SHAPE_SIZE = 128
    const val DETAIL_SIZE = 32

    /** R coverage, G cloud type (0 stratus, 1 cumulus), B density multiplier, A 255. */
    fun weatherMap(seed: Long, size: Int = WEATHER_SIZE): ByteArray {
        val out = ByteArray(size * size * 4)
        val s = seed.toInt()
        for (y in 0 until size) for (x in 0 until size) {
            val u = x.toFloat() / size
            val v = y.toFloat() / size
            val low = perlinFbm2(u, v, 4, 4, s) * 0.5f + 0.5f
            val cells = worleyFbm2(u, v, 4, s + 11)
            val coverage = saturate(remap(low, 1f - cells, 1f, 0f, 1f) * 1.15f)
            val type = saturate(perlinFbm2(u, v, 2, 3, s + 23) * 0.7f + 0.5f)
            val density = saturate(perlinFbm2(u, v, 8, 2, s + 37) * 0.5f + 0.75f)
            store(out, (y * size + x) * 4, rgba(coverage, type, density, 1f))
        }
        return out
    }

    /** The flat layer's shape: R Perlin-Worley, G B A Worley octaves at 2, 4 and 8 times the base frequency. */
    fun flatDetail(seed: Long, size: Int = FLAT_DETAIL_SIZE): ByteArray {
        val out = ByteArray(size * size * 4)
        val s = seed.toInt() xor FLAT_SALT
        for (y in 0 until size) for (x in 0 until size) {
            val u = x.toFloat() / size
            val v = y.toFloat() / size
            val perlin = perlinFbm2(u, v, 4, 4, s) * 0.5f + 0.5f
            val r = saturate(remap(perlin, worleyFbm2(u, v, 4, s + 1) - 1f, 1f, 0f, 1f))
            val texel = rgba(r, worleyFbm2(u, v, 8, s + 2), worleyFbm2(u, v, 16, s + 3), worleyFbm2(u, v, 32, s + 4))
            store(out, (y * size + x) * 4, texel)
        }
        return out
    }

    /** 3D shape noise: R Perlin-Worley, G B A Worley fbm at increasing frequencies. Slices run in parallel. */
    fun shape(seed: Long, size: Int = SHAPE_SIZE): ByteArray {
        val out = ByteArray(size * size * size * 4)
        val s = seed.toInt() xor SHAPE_SALT
        IntStream.range(0, size).parallel().forEach { z ->
            val w = z.toFloat() / size
            for (y in 0 until size) for (x in 0 until size) {
                val u = x.toFloat() / size
                val v = y.toFloat() / size
                val perlin = perlinFbm3(u, v, w, 4, s) * 0.5f + 0.5f
                val r = saturate(remap(perlin, worleyFbm3(u, v, w, 4, s + 1) - 1f, 1f, 0f, 1f))
                val g = worleyFbm3(u, v, w, 4, s + 2)
                val texel = rgba(r, g, worleyFbm3(u, v, w, 8, s + 3), worleyFbm3(u, v, w, 16, s + 4))
                store(out, ((z * size + y) * size + x) * 4, texel)
            }
        }
        return out
    }

    /** 3D detail noise: R G B Worley fbm at increasing frequencies, A 255. */
    fun detail(seed: Long, size: Int = DETAIL_SIZE): ByteArray {
        val out = ByteArray(size * size * size * 4)
        val s = seed.toInt() xor DETAIL_SALT
        IntStream.range(0, size).parallel().forEach { z ->
            val w = z.toFloat() / size
            for (y in 0 until size) for (x in 0 until size) {
                val u = x.toFloat() / size
                val v = y.toFloat() / size
                val r = worleyFbm3(u, v, w, 2, s)
                val texel = rgba(r, worleyFbm3(u, v, w, 4, s + 1), worleyFbm3(u, v, w, 8, s + 2), 1f)
                store(out, ((z * size + y) * size + x) * 4, texel)
            }
        }
        return out
    }
}

private fun saturate(v: Float): Float = v.coerceIn(0f, 1f)

private fun remap(v: Float, lo: Float, hi: Float, newLo: Float, newHi: Float): Float =
    newLo + (v - lo) / (hi - lo).coerceAtLeast(1e-6f) * (newHi - newLo)

private fun rgba(r: Float, g: Float, b: Float, a: Float): Int =
    (byte(r).toInt() and 0xFF) or ((byte(g).toInt() and 0xFF) shl 8) or ((byte(b).toInt() and 0xFF) shl 16) or
        (byte(a).toInt() shl 24)

private fun store(out: ByteArray, i: Int, texel: Int) {
    out[i] = texel.toByte()
    out[i + 1] = (texel shr 8).toByte()
    out[i + 2] = (texel shr 16).toByte()
    out[i + 3] = (texel shr 24).toByte()
}

private fun byte(v: Float): Byte = (saturate(v) * 255f + 0.5f).toInt().toByte()

private const val FLAT_SALT = 0x2f6b1a3
private const val SHAPE_SALT = 0x5a3c9e1
private const val DETAIL_SALT = 0x7e41d05
