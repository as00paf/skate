package com.pafoid.skate.engine.render.particles

import kotlin.random.Random

/**
 * The random values one particle is launched with, from its run's seed and its number alone (SplitMix64), so a replay
 * launches any particle again without drawing the ones before it. Reused: allocates nothing per particle.
 */
internal class LaunchRandom : Random() {
    private var state = 0L

    fun at(seed: Int, number: Int): LaunchRandom {
        state = mix((seed.toLong() shl Int.SIZE_BITS) or (number.toLong() and 0xFFFF_FFFFL))
        return this
    }

    override fun nextBits(bitCount: Int): Int {
        state += GOLDEN_GAMMA
        return if (bitCount == 0) 0 else (mix(state) ushr (Long.SIZE_BITS - bitCount)).toInt()
    }

    private fun mix(value: Long): Long {
        var z = value
        z = (z xor (z ushr 30)) * MIX_A
        z = (z xor (z ushr 27)) * MIX_B
        return z xor (z ushr 31)
    }
}

private const val GOLDEN_GAMMA = -0x61c8864680b583ebL
private const val MIX_A = -0x40a7b892e31b1a47L
private const val MIX_B = -0x6b2fb644ecceee15L
