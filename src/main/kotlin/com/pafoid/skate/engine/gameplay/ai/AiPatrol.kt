package com.pafoid.skate.engine.gameplay.ai

import com.pafoid.skate.engine.assets.ai.PatrolMode
import kotlin.random.Random

/** The next patrol point, pure. */
object AiPatrol {

    /**
     * The point after [current] of [count], walking in [direction] (1 or -1): LOOP wraps round, PING_PONG turns back at
     * either end, RANDOM picks another point. Returns the point and the direction to keep.
     */
    fun next(mode: PatrolMode, count: Int, current: Int, direction: Int, random: Random): Pair<Int, Int> {
        if (count <= 1) return 0 to 1
        return when (mode) {
            PatrolMode.LOOP -> (current + 1).mod(count) to 1
            PatrolMode.PING_PONG -> {
                val dir = if (current + direction !in 0 until count) -direction else direction
                current + dir to dir
            }
            PatrolMode.RANDOM -> {
                val pick = random.nextInt(count - 1)
                (if (pick >= current) pick + 1 else pick) to 1
            }
        }
    }
}
