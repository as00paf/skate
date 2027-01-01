package com.pafoid.skate.engine.gameplay.gait

import com.pafoid.skate.engine.animation.MotionWarp
import kotlin.math.exp

/** How far a leg goes out and folds, as shares of its length. */
internal object LegReach {
    private const val EASY_REACH = 0.92f
    private const val EASY_FOLD = 0.65f
    private const val FOLDS = 0.15f
    private const val MOST_REACH = 0.98f
    private const val LETS_GO = 0.1f

    /** What to multiply the way to a foot with. A swinging leg eases into its full length: its knee never snaps. */
    fun reached(share: Float, away: Float): Float {
        val room = MOST_REACH - EASY_REACH
        val eased = if (share > EASY_REACH) EASY_REACH + room * (1f - exp((EASY_REACH - share) / room)) else share
        val firm = minOf(share, MOST_REACH)
        return (firm + (eased - firm) * MotionWarp.ease(away / LETS_GO)) / share
    }

    /** The same for a leg that folds tight: at this pace its knee would whip forward. */
    fun folded(share: Float): Float =
        if (share < EASY_FOLD) (EASY_FOLD - FOLDS * (1f - exp((share - EASY_FOLD) / FOLDS))) / share else 1f
}
