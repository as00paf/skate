package com.pafoid.skate.engine.gameplay.ground

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** The edge of a step, [at] metres along the way up it: the ground is at [low] before it and at [high] after. */
data class StepNose(val at: Float, val low: Float, val high: Float) {
    val rise: Float get() = high - low
}

/** The ramp onto a step: [ramp] metres long, and up [early] metres before the edge. */
data class StepLead(val ramp: Float, val early: Float)

/**
 * The way of a round foot over the ramp that joins the edges of steps, [noses] in their order going up. A step without
 * another close below it gets a ramp of its own, the [lead].
 */
class StepPath(
    noses: List<StepNose>, private val radius: Float, private val descending: Boolean, lead: (StepNose) -> StepLead,
) {
    private val bottom = noses.first().low
    private val top = noses.last().high

    private class Piece(val from: Float, val fromY: Float, val to: Float, val toY: Float) {
        private val slope = if (to > from) (toY - fromY) / (to - from) else 0f
        private val lean = slope / sqrt(1f + slope * slope)

        fun lift(at: Float, radius: Float): Float {
            val touch = (at + radius * lean).coerceIn(from, to)
            val aside = touch - at
            if (aside * aside >= radius * radius) return Float.NEGATIVE_INFINITY
            return fromY + slope * (touch - from) - radius + sqrt(radius * radius - aside * aside)
        }
    }

    private val pieces = ArrayList<Piece>()

    /** Height of the step it starts at or is next on the way up, in metres. */
    val rise: Float = (noses.firstOrNull { it.at > 0f } ?: noses.last()).rise

    init {
        var from = Float.NEGATIVE_INFINITY
        noses.forEachIndexed { i, nose ->
            val tread = if (i > 0) nose.at - noses[i - 1].at else noses.getOrNull(1)?.let { it.at - nose.at }
            val own = lead(nose)
            val run = tread?.takeIf { it <= MAX_TREAD } ?: own.ramp
            val edge = max(from, nose.at - own.early)
            val foot = max(from, edge - run)
            pieces += Piece(min(max(from, foot - FAR), foot), nose.low, foot, nose.low)
            pieces += Piece(foot, nose.low, edge, nose.high)
            from = edge
        }
        pieces += Piece(from, top, from + FAR, top)
    }

    /** Height of the ground after the steps, going up them (1) or down (-1). */
    fun end(way: Float): Float = if (way < 0f) bottom else top

    /** Height of the lowest point of the foot when its middle is [at] metres along the way up. */
    fun height(at: Float): Float {
        val height = pieces.maxOf { it.lift(at, radius) }
        val below = if (descending) top - height else FADE
        return height + CLEARANCE * (min(height - bottom, below) / FADE).coerceIn(0f, 1f)
    }

    companion object {
        /** Steps closer to each other than this are one stair, in metres. */
        const val MAX_TREAD = 0.6f

        /**
         * Metres the foot stays clear of the edges it passes: it moves in straight lines from step to step of the
         * physics, and Bullet stops what comes closer than 2 cm.
         */
        const val CLEARANCE = 0.025f

        /** Metres above the ground, and below the top on the way down, where the clearance is reached. */
        private const val FADE = 0.1f
        private const val FAR = 100f
    }
}
