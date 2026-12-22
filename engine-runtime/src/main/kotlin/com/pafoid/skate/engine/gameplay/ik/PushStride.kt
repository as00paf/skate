package com.pafoid.skate.engine.gameplay.ik

import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin

/**
 * The back foot leaves the deck, steps down beside the board, stays planted while the board rolls on, and steps back.
 * A cycle is a normalized time 0..1: the foot reaches the ground by `lift`, stays planted until `plant`, is back on
 * the deck by `back`, and rests there for the rest of the cycle.
 */
object PushStride {

    enum class Phase { DECK, LIFT, PLANTED, RETURN }

    /** 0 <= lift <= plant <= back <= 1. */
    data class Timing(val lift: Float, val plant: Float, val back: Float)

    /** [t] is wrapped to 0..1; negative means not pushing. */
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

    /** 0 on the deck, 1 on the ground. */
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

    /** Meters above the straight path between deck and ground, so the foot steps instead of sliding. */
    fun stepHeight(t: Float, timing: Timing, height: Float): Float {
        val c = wrap(t)
        val f = when (phase(t, timing)) {
            Phase.LIFT -> fraction(c, 0f, timing.lift)
            Phase.RETURN -> fraction(c, timing.plant, timing.back)
            else -> return 0f
        }
        return sin(f * PI.toFloat()) * height
    }

    /** -1 when not playing [pushState]. A gameplay [override] wins when it is not negative. */
    fun cycle(state: String?, stateTime: Float, pushState: String, override: Float = -1f): Float = when {
        override >= 0f -> override
        pushState.isNotEmpty() && state != null && state.equals(pushState, ignoreCase = true) -> wrap(stateTime)
        else -> -1f
    }

    /**
     * The rider pushes in front of itself (the toe side), so the side follows its facing across the board. When the
     * rider faces along the board, the foot goes to its own side ([legSide]: +1 left leg).
     */
    fun plantSide(riderForward: Vector3f, riderRight: Vector3f, boardRight: Vector3f, legSide: Float): Float {
        val facing = riderForward.dot(boardRight)
        if (abs(facing) >= 0.3f) return if (facing > 0f) 1f else -1f
        return if (riderRight.dot(boardRight) * legSide >= 0f) 1f else -1f
    }

    /** [cycle] restarted at [start] (0..1), so 0 is when the foot leaves the deck; -1 stays -1. */
    fun shift(cycle: Float, start: Float): Float = if (cycle < 0f) cycle else wrap(cycle - start)

    /** [held] follows [fresh] only when they are more than [maxStride] apart, so the leg never reaches farther. */
    fun hold(held: Vector3f, fresh: Vector3f, maxStride: Float): Vector3f {
        val d = held.distance(fresh)
        if (d > maxStride && d > 0f) held.sub(fresh).mul(maxStride / d).add(fresh)
        return held
    }

    private fun wrap(t: Float): Float = t - floor(t)

    private fun fraction(t: Float, from: Float, to: Float): Float = if (to <= from) 1f else ((t - from) / (to - from)).coerceIn(0f, 1f)

    private fun smooth(x: Float): Float = x * x * (3f - 2f * x)
}
