package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.gameplay.STANDARD_GRAVITY
import org.joml.Vector3f
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * How he flies off a swing bar. The swing's own speed would throw him anywhere from straight up to twice as far as is
 * believable, so a good swing is given the speed that lands him from [OverheadTuning.releaseNear] to
 * [OverheadTuning.releaseFar] metres from the bar: farther the farther its own speed would. A weak one keeps its own.
 */
object SwingRelease {

    /** m/s, boosted along the swing and up. */
    fun velocity(hold: BarHold, t: OverheadTuning, gravity: Float = STANDARD_GRAVITY): Vector3f {
        val speed = hold.rate * t.handReach
        val way = if (speed < -TURNING) -1f else 1f
        val forward = way * cos(hold.angle) * speed + if (speed == 0f) 0f else t.releaseBoost
        val up = sin(hold.angle) * speed + t.releaseUp
        val drop = t.handReach * (1f - cos(hold.angle))
        val off = Flight(way * sin(hold.angle) * t.handReach, drop, forward, up, gravity)
        val swing = sqrt(speed * speed + 2f * gravity * drop)
        val shaped = shaped(off, t)
        val share = (swing / GOOD_SWING).coerceAtMost(1f)
        val flat = forward + (shaped.forward - forward) * share
        return Vector3f(hold.along).mul(way * flat).add(0f, up + (shaped.up - up) * share, 0f)
    }

    private fun shaped(own: Flight, t: OverheadTuning): Flight {
        val inFront = own.ahead >= 0f
        val lands = landing(own.lands, t, inFront)
        val steepest = Math.toRadians(t.releaseMaxRise.toDouble()).toFloat()
        val rise = atan2(own.up, own.forward.coerceAtLeast(0f)).coerceAtMost(steepest)
            .let { if (inFront) it.coerceAtLeast(minOf(LEAST_RISE, steepest)) else it }
        val length = (lands - own.ahead).coerceAtLeast(0f)
        val fall = (length * tan(rise) + own.drop).coerceAtLeast(MIN_FALL)
        val forward = length * sqrt(own.gravity / (2f * fall))
        return Flight(own.ahead, own.drop, forward, forward * tan(rise), own.gravity)
    }

    private fun landing(own: Float, t: OverheadTuning, inFront: Boolean): Float {
        val room = (t.releaseFar - t.releaseNear).coerceAtLeast(MIN_ROOM)
        val past = own - t.releaseNear
        return when {
            past > 0f -> t.releaseNear + room * (1f - exp(-past / room))
            inFront -> t.releaseNear
            else -> own
        }
    }

    /** From [ahead] of the bar and [drop] over the height at which his feet hang straight down, which he lands at. */
    private class Flight(val ahead: Float, val drop: Float, val forward: Float, val up: Float, val gravity: Float) {
        /** Metres from the bar. */
        val lands: Float get() = ahead + forward * (up + sqrt(up * up + 2f * gravity * drop)) / gravity
    }

    /** m/s backward: slower than this he is at the end of the swing, and still flies the way he faces. */
    private const val TURNING = 1.5f

    /** m/s through the lowest point. */
    private const val GOOD_SWING = 5f

    /** Radians. */
    private const val LEAST_RISE = 0.26f

    /** Metres. */
    private const val MIN_FALL = 0.01f
    private const val MIN_ROOM = 0.01f
}
