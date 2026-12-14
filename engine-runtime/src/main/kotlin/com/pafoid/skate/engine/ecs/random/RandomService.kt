package com.pafoid.skate.engine.ecs.random

import kotlin.random.Random

/**
 * SplitMix64: the same seed gives the same values on every run, JVM and platform. Not thread-safe: use one stream per
 * thread or system.
 */
class RandomStream internal constructor(val name: String, seed: Long) : Random() {
    private var state = seed

    /** Values drawn since the last reset; handy when checking that a system draws the same amount each run. */
    var draws: Long = 0
        private set

    internal fun reset(seed: Long) {
        state = seed
        draws = 0
    }

    override fun nextLong(): Long {
        draws++
        state += GOLDEN_GAMMA
        return mix64(state)
    }

    override fun nextBits(bitCount: Int): Int =
        if (bitCount <= 0) 0 else (nextLong() ushr (64 - bitCount)).toInt()

    override fun nextInt(): Int = (nextLong() ushr 32).toInt()

    fun range(min: Float, max: Float): Float = min + nextFloat() * (max - min)

    fun chance(p: Float): Boolean = nextFloat() < p

    fun <T> pick(items: List<T>): T = items[nextInt(items.size)]
}

/**
 * Each stream's sequence depends only on the [seed] and its own name, so adding a stream (or a system that draws from
 * one) never shifts the values of the others. Every Play run starts the streams again from the seed ([restart], called
 * by `SystemManager` when the scene starts running).
 */
class RandomService(seed: Long = DEFAULT_RANDOM_SEED) {
    var seed: Long = seed
        private set

    private val streams = LinkedHashMap<String, RandomStream>()

    val streamNames: List<String> @Synchronized get() = streams.keys.toList()

    @Synchronized
    fun stream(name: String): RandomStream {
        require(name.isNotBlank()) { "Random stream name must not be blank" }
        return streams.getOrPut(name) { RandomStream(name, streamSeed(seed, name)) }
    }

    /** Streams already handed out keep working with the new seed. */
    @Synchronized
    fun reseed(newSeed: Long) {
        seed = newSeed
        streams.values.forEach { it.reset(streamSeed(newSeed, it.name)) }
    }

    fun restart() = reseed(seed)
}

internal const val GOLDEN_GAMMA = -0x61c8864680b583ebL // 0x9E3779B97F4A7C15

internal fun mix64(value: Long): Long {
    var z = value
    z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L // 0xBF58476D1CE4E5B9
    z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L // 0x94D049BB133111EB
    return z xor (z ushr 31)
}

const val DEFAULT_RANDOM_SEED = 20_240_601L

/** `-Dskate.seed=1234` overrides the seed everywhere (testing, bug reports). */
const val SEED_SYSTEM_PROPERTY = "skate.seed"

/** Seed of stream [name] under [seed]: a hash of both, so streams do not depend on each other. */
fun streamSeed(seed: Long, name: String): Long = mix64(mix64(seed) xor fnv1a64(name))

fun parseSeed(value: String?): Long? {
    val text = value?.trim()?.replace("_", "") ?: return null
    if (text.isEmpty()) return null
    val negative = text.startsWith("-")
    val digits = text.removePrefix("-")
    val parsed = if (digits.startsWith("0x", ignoreCase = true)) digits.substring(2).toULongOrNull(16)?.toLong()
    else digits.toLongOrNull()
    return parsed?.let { if (negative) -it else it }
}

/** The seed a run uses: the [SEED_SYSTEM_PROPERTY] ([property]), then the player's settings, then the project's. */
fun resolveSeed(project: Long, settings: Long? = null, property: String? = System.getProperty(SEED_SYSTEM_PROPERTY)): Long =
    parseSeed(property) ?: settings ?: project

/** A fresh seed for "Randomize" buttons; not deterministic on purpose. */
fun newSeed(): Long = Random.Default.nextLong(1, Int.MAX_VALUE.toLong())

private fun fnv1a64(text: String): Long {
    var hash = -0x340d631b7bdddcdbL // 0xCBF29CE484222325
    for (b in text.toByteArray(Charsets.UTF_8)) {
        hash = hash xor (b.toLong() and 0xff)
        hash *= 0x100000001b3L
    }
    return hash
}
