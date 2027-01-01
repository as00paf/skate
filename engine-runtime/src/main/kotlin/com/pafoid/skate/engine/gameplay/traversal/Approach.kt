package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import org.joml.Vector3f

/**
 * Takes a body that comes [from] somewhere at [speed] into a move that begins at [start]: it keeps its speed at first
 * and is on the move's own path after [SECONDS]. He turns into it from [turned], radians off the way the move faces.
 */
class Approach(private val start: Vector3f, from: Vector3f, speed: Vector3f, private val turned: Float = 0f) {
    private val gap = Vector3f(from).sub(start)
    private val surplus = Vector3f(speed)
    private var time = 0f

    /** From the move's path to the body. */
    val off = Vector3f(gap)

    /** Radians from the way the move faces to the way he does. */
    var turn = turned
        private set

    /** [dt] later, as the move's path reaches [to]. */
    fun advance(to: Vector3f, dt: Float): Vector3f {
        if (time == 0f) matchPace(to, dt)
        time += dt
        val u = (time / SECONDS).coerceAtMost(1f)
        val left = 1f - MotionWarp.ease(u)
        turn = turned * left
        off.set(gap).mul(left)
        return off.fma(SECONDS * u * (1f - u) * (1f - u), surplus)
    }

    /** Turns with the object the move is played on. */
    fun carry(carrier: HoldCarrier) {
        carrier.turn(gap)
        carrier.turn(surplus)
    }

    private fun matchPace(to: Vector3f, dt: Float) {
        val falls = surplus.y < -MIN_FALL
        surplus.fma(-1f / dt.coerceAtLeast(MIN_DT), Vector3f(to).sub(start))
        if (!falls && surplus.y < 0f) surplus.y = 0f
        val fast = surplus.length()
        if (fast > MAX_SURPLUS) surplus.mul(MAX_SURPLUS / fast)
    }

    private companion object {
        const val SECONDS = 0.25f

        /** m/s: carries him 0.15 m past the path; more would put him in the wall he catches. */
        const val MAX_SURPLUS = 4f
        const val MIN_DT = 1e-4f

        /** m/s: slower down than this he stands, and must not sink into the floor as a move lifts him. */
        const val MIN_FALL = 0.5f
    }
}
