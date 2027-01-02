package com.pafoid.skate.engine.physics3d

import org.joml.Vector3f
import kotlin.math.hypot
import kotlin.math.max

/**
 * What one character may get from another through a loose body wedged between them. The solver drives such a body's
 * corners and overlaps apart far faster than anyone walks; the character is held to the speed of the one that pushes.
 */
internal class SqueezeLimit {
    private val from = Vector3f()
    private val given = Vector3f()
    private val moved = Vector3f()
    private var seconds = 0f
    private var lastPusher = 0f
    private var remembered = 0f

    /** Horizontal metres per second the character went into the step with. */
    val speed: Float get() = hypot(given.x, given.z)

    /** Before a step of [dt] seconds from [feet] at [velocity]. */
    fun start(feet: Vector3f, velocity: Vector3f, dt: Float) {
        from.set(feet)
        given.set(velocity)
        seconds = dt
        remembered -= dt
    }

    /** The ground takes the character along, so [velocity] is what it goes into the step with. */
    fun carriedAt(velocity: Vector3f) {
        given.set(velocity)
    }

    /** The character was placed: the step says nothing about a push. */
    fun cancel() {
        seconds = 0f
        remembered = 0f
    }

    /**
     * After the step: brings [feet] and [velocity], in place, down to what a push at the speed of the fastest [pusher]
     * can do. False when nothing pushed the character, or no other character did.
     */
    fun hold(feet: Vector3f, velocity: Vector3f, pusher: () -> Float?): Boolean {
        val push = (if (isPushed(feet, velocity)) remember(pusher()) else null) ?: return false
        val fastest = max(speed, push)
        val rise = max(given.y, MAX_RISE)
        slow(moved, fastest, rise)
        from.fma(seconds, moved, feet)
        slow(velocity, fastest, rise)
        return true
    }

    /** True when something other than the character's own [speed] took it to [feet] or gave it [velocity]. */
    private fun isPushed(feet: Vector3f, velocity: Vector3f): Boolean {
        if (seconds <= 0f) return false
        feet.sub(from, moved).div(seconds)
        return max(hypot(moved.x, moved.z), hypot(velocity.x, velocity.z)) > speed + TOLERANCE ||
            max(moved.y, velocity.y) > max(given.y, MAX_RISE) + TOLERANCE
    }

    /** A body thrown by the squeeze loses touch with the pusher before it has spent its speed on the character. */
    private fun remember(pusher: Float?): Float? {
        if (pusher != null) {
            lastPusher = pusher
            remembered = MEMORY
        }
        return lastPusher.takeIf { remembered > 0f }
    }

    private fun slow(v: Vector3f, horizontal: Float, rise: Float) {
        val length = hypot(v.x, v.z)
        val k = if (length > horizontal) horizontal / length else 1f
        v.set(v.x * k, minOf(v.y, rise), v.z * k)
    }

    companion object {
        private const val TOLERANCE = 0.01f

        /** Metres per second a tipping body may still lift a character with: a few centimetres high. */
        private const val MAX_RISE = 1f

        /** Seconds. */
        private const val MEMORY = 0.1f

        /** A body heavier than both characters, such as a car, moves for its own reasons. */
        fun passesPush(body: Float, character: Float, pusher: Float): Boolean = body > 0f && body <= character + pusher
    }
}
