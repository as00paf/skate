package com.pafoid.skate.engine.procedural

import com.pafoid.skate.engine.ecs.random.streamSeed

/**
 * Every seed is a hash of the project seed and a name, never drawn from a sequential `RandomStream`, so a result
 * depends neither on generation order, thread count nor what other systems draw: a chunk regenerates identically on its
 * own.
 *
 * Names: `"terrain/<entity>"`, `"<base>/<layer>"` for a noise layer, `"<base>/scatter/<rule>/<cx>,<cz>"` for per-chunk
 * placement.
 */
object ProceduralSeeds {

    /** [offset] is a per-object reroll; 0 keeps the plain name, so existing content is unchanged. */
    fun seed(projectSeed: Long, name: String, offset: Int = 0): Long =
        streamSeed(projectSeed, if (offset == 0) name else "$name#$offset")

    /** Both halves count. */
    fun noiseSeed(projectSeed: Long, name: String, offset: Int = 0): Int = fold(seed(projectSeed, name, offset))

    fun chunkSeed(projectSeed: Long, name: String, cx: Int, cz: Int, offset: Int = 0): Long =
        seed(projectSeed, "$name/$cx,$cz", offset)

    fun fold(seed: Long): Int = (seed xor (seed ushr 32)).toInt()

    fun field(settings: NoiseSettings, projectSeed: Long, name: String, offset: Int = 0): NoiseField =
        NoiseField(settings, noiseSeed(projectSeed, name, offset))
}
