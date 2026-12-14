package com.pafoid.skate.engine.procedural

import com.pafoid.skate.engine.ecs.random.streamSeed

/**
 * A hash of the project seed and a name, never a sequential stream, so a chunk regenerates identically whatever the
 * order, threads or other systems' draws.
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
