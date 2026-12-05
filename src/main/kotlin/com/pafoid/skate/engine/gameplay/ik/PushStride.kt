package com.pafoid.skate.engine.gameplay.ik

import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * The math of a push (ANI-42): while a rider pushes, the push foot (the back one) leaves its spot on the deck, steps
 * down beside the board, stays planted on the ground while the board rolls on, and steps back onto the deck. The front
 * foot stays on the deck. Pure: cycle time in, phase, blend and goals out.
 *
 * One push cycle is a normalized time 0..1 split by [Timing]: the foot lifts off the deck and reaches the ground by
 * `lift`, stays planted until `plant`, is back on the deck by `back`, and rests on the deck for the rest of the cycle.
 */
object PushStride {

    enum class Phase { DECK, LIFT, PLANTED, RETURN }

    /** Ends of the phases of one push cycle, as normalized times with 0 <= lift <= plant <= back <= 1. */
    data class Timing(val lift: Float, val plant: Float, val back: Float)

    /** The phase the push foot is in at cycle time [t] (wrapped to 0..1); a negative [t] means not pushing. */
    fun phase(t: Float, timing: Timing): Phase {
        if (t < 0f) return Phase.DECK
        val c = wrap(t)
        return when {
            c < timing.lift -> Phase.LIFT
            c < timing.plant -> Phase.PLANTED
            c < timing.back -> Phase.RETURN
            else -> Phase.DECK
        }
    }

    /** How far the push foot is from the deck toward the ground at cycle time [t]: 0 on the deck, 1 on the ground. */
    fun groundBlend(t: Float, timing: Timing): Float {
        if (t < 0f) return 0f
        val c = wrap(t)
        return when (phase(t, timing)) {
            Phase.DECK -> 0f
            Phase.PLANTED -> 1f
            Phase.LIFT -> smooth(fraction(c, 0f, timing.lift))
            Phase.RETURN -> 1f - smooth(fraction(c, timing.plant, timing.back))
        }
    }

    /** Height (m) the foot is raised above the straight path between deck and ground, so it steps instead of sliding. */
    fun stepHeight(t: Float, timing: Timing, height: Float): Float {
        val c = wrap(t)
        val f = when (phase(t, timing)) {
            Phase.LIFT -> fraction(c, 0f, timing.lift)
            Phase.RETURN -> fraction(c, timing.plant, timing.back)
            else -> return 0f
        }
        return sin(f * PI.toFloat()) * height
    }

    /**
     * Cycle time of the push from the animator: the [state]'s normalized time while it plays [pushState] (case
     * ignored), -1 otherwise. A gameplay [override] (0..1) wins when it is not negative.
     */
    fun cycle(state: String?, stateTime: Float, pushState: String, override: Float = -1f): Float = when {
        override >= 0f -> override
        pushState.isNotEmpty() && state != null && state.equals(pushState, ignoreCase = true) -> wrap(stateTime)
        else -> -1f
    }

    /**
     * Side of the board the push foot plants on: +1 toward the board's +X, -1 toward -X. The rider pushes in front of
     * itself (the toe side), so the side follows the rider's facing [riderForward] across the board's [boardRight].
     * When the rider faces along the board, the foot goes to its own side: [legSide] (+1 left leg, -1 right leg) along
     * the rider's [riderRight].
     */
    fun plantSide(riderForward: Vector3f, riderRight: Vector3f, boardRight: Vector3f, legSide: Float): Float {
        val facing = riderForward.dot(boardRight)
        if (abs(facing) >= 0.3f) return if (facing > 0f) 1f else -1f
        return if (riderRight.dot(boardRight) * legSide >= 0f) 1f else -1f
    }

    /**
     * The planted foot holds its spot on the ground while the board rolls on (the push itself): [held] keeps where the
     * foot was planted, and is pulled after [fresh] (the spot beside the board this frame) only when the two are more
     * than [maxStride] apart, so the leg never has to reach farther than that.
     */
    fun hold(held: Vector3f, fresh: Vector3f, maxStride: Float): Vector3f {
        val d = held.distance(fresh)
        if (d > maxStride && d > 0f) held.sub(fresh).mul(maxStride / d).add(fresh)
        return held
    }

    private fun wrap(t: Float): Float = t - kotlin.math.floor(t)

    private fun fraction(t: Float, from: Float, to: Float): Float = if (to <= from) 1f else ((t - from) / (to - from)).coerceIn(0f, 1f)

    private fun smooth(x: Float): Float = x * x * (3f - 2f * x)
}
