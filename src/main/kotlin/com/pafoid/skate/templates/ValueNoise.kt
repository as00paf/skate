package com.pafoid.skate.templates

import kotlin.math.floor

internal object ValueNoise {
    fun fractal(u: Float, v: Float, period: Int, seed: Int, octaves: Int): Float {
        var sum = 0f
        var total = 0f
        var weight = 0.5f
        for (octave in 0 until octaves) {
            val cells = period shl octave
            sum += weight * noise(u * cells, v * cells, cells, seed + octave)
            total += weight
            weight /= 2f
        }
        return sum / total
    }

    private fun noise(x: Float, y: Float, period: Int, seed: Int): Float {
        val ix = floor(x).toInt()
        val iy = floor(y).toInt()
        val fx = smooth(x - ix)
        fun row(j: Int): Float {
            val left = hash(ix % period, j % period, seed)
            return left + (hash((ix + 1) % period, j % period, seed) - left) * fx
        }
        val low = row(iy)
        return low + (row(iy + 1) - low) * smooth(y - iy)
    }

    fun smooth(t: Float) = t * t * (3f - 2f * t)

    fun hash(x: Int, y: Int, seed: Int): Float {
        var h = x * 374761393 + y * 668265263 + seed * 1274126177
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)) and 0xffff) / 65535f
    }
}
