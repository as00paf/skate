package com.pafoid.skate.engine.gameplay.skate.player

import kotlin.math.PI
import kotlin.math.sin

/**
 * Where the feet go while the board turns through a flip or a shove-it, from the trick's progress (0 at the pop, 1 at
 * the catch): they rise off the deck so the board turns under them, then come back down to catch it. Pure; the
 * deck lock adds them to its goals.
 */
object TrickFeet {
    /** Progress by which the feet are fully up. */
    const val RISE_END = 0.25f

    /** Progress from which the feet come down to the deck. */
    const val CATCH_START = 0.75f

    /** Progress by which a flip's front foot is back above the deck. */
    const val FLICK_END = 0.5f

    /** Meters above the deck. */
    fun lift(trick: TrickType?, progress: Float, tuning: TrickTuning): Float {
        val height = when (trick) {
            TrickType.KICKFLIP, TrickType.HEELFLIP -> tuning.flipFootLift
            TrickType.SHOVE_IT, TrickType.THREE_SIXTY_SHOVE_IT,
            TrickType.FRONTSIDE_SHOVE_IT, TrickType.FRONTSIDE_THREE_SIXTY_SHOVE_IT,
            -> tuning.shoveItFootLift
            TrickType.OLLIE, null -> return 0f
        }
        val p = progress.coerceIn(0f, 1f)
        return height * smooth(p / RISE_END) * (1f - smooth((p - CATCH_START) / (1f - CATCH_START)))
    }

    /**
     * Meters toward the rider's toe side: a kickflip's front foot flicks out over the toe edge, a heelflip's over the
     * heel edge.
     */
    fun frontFlick(trick: TrickType?, progress: Float, tuning: TrickTuning): Float {
        val side = when (trick) {
            TrickType.KICKFLIP -> 1f
            TrickType.HEELFLIP -> -1f
            else -> 0f
        }
        val p = progress.coerceIn(0f, 1f)
        return if (p >= FLICK_END) 0f else side * tuning.flipFlick * sin(p / FLICK_END * PI.toFloat())
    }

    private fun smooth(x: Float): Float {
        val t = x.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
