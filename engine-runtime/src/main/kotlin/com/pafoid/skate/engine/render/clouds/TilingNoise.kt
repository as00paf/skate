package com.pafoid.skate.engine.render.clouds

import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sqrt

/** Tiling noise in 0..1 coordinates: every function repeats every 1 along each axis. */
object TilingNoise {
    /** Gradient noise in about -1..1 at ([x], [y]) in 0..1, repeating every 1 with [period] lattice cells per side. */
    fun perlin2(x: Float, y: Float, period: Int, seed: Int): Float {
        val fx = x * period
        val fy = y * period
        val x0 = floor(fx).toInt()
        val y0 = floor(fy).toInt()
        val tx = fx - x0
        val ty = fy - y0
        fun g(dx: Int, dy: Int) =
            gradient2(hash(wrap(x0 + dx, period), wrap(y0 + dy, period), 0, seed), tx - dx, ty - dy)
        val a = g(0, 0)
        val b = g(1, 0)
        val c = g(0, 1)
        val d = g(1, 1)
        val u = fade(tx)
        return lerp(lerp(a, b, u), lerp(c, d, u), fade(ty))
    }

    fun perlin3(x: Float, y: Float, z: Float, period: Int, seed: Int): Float {
        val fx = x * period
        val fy = y * period
        val fz = z * period
        val x0 = floor(fx).toInt()
        val y0 = floor(fy).toInt()
        val z0 = floor(fz).toInt()
        val tx = fx - x0
        val ty = fy - y0
        val tz = fz - z0
        val u = fade(tx)
        val v = fade(ty)
        val w = fade(tz)
        fun g(dx: Int, dy: Int, dz: Int) =
            gradient3(hash(wrap(x0 + dx, period), wrap(y0 + dy, period), wrap(z0 + dz, period), seed), tx - dx, ty - dy,
                tz - dz)
        val near = lerp(lerp(g(0, 0, 0), g(1, 0, 0), u), lerp(g(0, 1, 0), g(1, 1, 0), u), v)
        val far = lerp(lerp(g(0, 0, 1), g(1, 0, 1), u), lerp(g(0, 1, 1), g(1, 1, 1), u), v)
        return lerp(near, far, w)
    }

    /** 1 at a feature point, falling to 0 one cell away: inverted cellular noise, repeating every 1. */
    fun worley2(x: Float, y: Float, cells: Int, seed: Int): Float {
        val fx = x * cells
        val fy = y * cells
        val cx = floor(fx).toInt()
        val cy = floor(fy).toInt()
        var best = Float.MAX_VALUE
        for (j in -1..1) for (i in -1..1) {
            val px = cx + i
            val py = cy + j
            val h = hash(wrap(px, cells), wrap(py, cells), 0, seed)
            val dx = px + unit(h) - fx
            val dy = py + unit(h * HASH_MUL + 1) - fy
            val d = dx * dx + dy * dy
            if (d < best) best = d
        }
        return 1f - sqrt(best).coerceIn(0f, 1f)
    }

    fun worley3(x: Float, y: Float, z: Float, cells: Int, seed: Int): Float {
        val fx = x * cells
        val fy = y * cells
        val fz = z * cells
        val cx = floor(fx).toInt()
        val cy = floor(fy).toInt()
        val cz = floor(fz).toInt()
        var best = Float.MAX_VALUE
        for (n in 0 until NEIGHBOURS_3D) {
            val px = cx + n % 3 - 1
            val py = cy + n / 3 % 3 - 1
            val pz = cz + n / 9 - 1
            val h = hash(wrap(px, cells), wrap(py, cells), wrap(pz, cells), seed)
            val dx = px + unit(h) - fx
            val dy = py + unit(h * HASH_MUL + 1) - fy
            val dz = pz + unit(h * HASH_MUL + 2) - fz
            best = min(best, dx * dx + dy * dy + dz * dz)
        }
        return 1f - sqrt(best).coerceIn(0f, 1f)
    }

    /** Octaves at doubling frequency and halving amplitude, normalised to the sum of the amplitudes. */
    fun perlinFbm2(x: Float, y: Float, period: Int, octaves: Int, seed: Int): Float {
        var sum = 0f
        var amplitude = 1f
        var total = 0f
        var p = period
        for (o in 0 until octaves) {
            sum += perlin2(x, y, p, seed + o) * amplitude
            total += amplitude
            amplitude *= 0.5f
            p *= 2
        }
        return sum / total
    }

    /** [perlinFbm2] in 3D, with three octaves. */
    fun perlinFbm3(x: Float, y: Float, z: Float, period: Int, seed: Int): Float {
        var sum = 0f
        var amplitude = 1f
        var total = 0f
        var p = period
        for (o in 0 until FBM3_OCTAVES) {
            sum += perlin3(x, y, z, p, seed + o) * amplitude
            total += amplitude
            amplitude *= 0.5f
            p *= 2
        }
        return sum / total
    }

    /** Three Worley octaves weighted 0.625, 0.25 and 0.125. */
    fun worleyFbm2(x: Float, y: Float, cells: Int, seed: Int): Float =
        worley2(x, y, cells, seed) * 0.625f + worley2(x, y, cells * 2, seed + 1) * 0.25f +
            worley2(x, y, cells * 4, seed + 2) * 0.125f

    fun worleyFbm3(x: Float, y: Float, z: Float, cells: Int, seed: Int): Float =
        worley3(x, y, z, cells, seed) * 0.625f + worley3(x, y, z, cells * 2, seed + 1) * 0.25f +
            worley3(x, y, z, cells * 4, seed + 2) * 0.125f
}

private fun gradient2(hash: Int, dx: Float, dy: Float): Float {
    return when (hash and 7) {
        0 -> dx + dy
        1 -> -dx + dy
        2 -> dx - dy
        3 -> -dx - dy
        4 -> dx * SQRT2
        5 -> -dx * SQRT2
        6 -> dy * SQRT2
        else -> -dy * SQRT2
    }
}

private fun gradient3(hash: Int, dx: Float, dy: Float, dz: Float): Float {
    return when (hash % 12) {
        0 -> dx + dy
        1 -> -dx + dy
        2 -> dx - dy
        3 -> -dx - dy
        4 -> dx + dz
        5 -> -dx + dz
        6 -> dx - dz
        7 -> -dx - dz
        8 -> dy + dz
        9 -> -dy + dz
        10 -> dy - dz
        else -> -dy - dz
    }
}

private fun hash(x: Int, y: Int, z: Int, seed: Int): Int {
    var h = seed * 0x27d4eb2d + x * 0x165667b1 + y * -0x3d4d51c3 + z * 0x1b873593
    h = (h xor (h ushr 15)) * -0x7a143595
    h = (h xor (h ushr 13)) * -0x3d4d51cb
    return (h xor (h ushr 16)) and Int.MAX_VALUE
}

private fun unit(h: Int): Float = (hash(h, 0, 0, 0x5bd1e995) and 0xFFFFFF) / 16_777_216f

private fun wrap(i: Int, period: Int): Int = Math.floorMod(i, period)

private fun fade(t: Float): Float = t * t * t * (t * (t * 6f - 15f) + 10f)

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private const val SQRT2 = 1.4142135f
private const val HASH_MUL = 31
private const val NEIGHBOURS_3D = 27
private const val FBM3_OCTAVES = 3
