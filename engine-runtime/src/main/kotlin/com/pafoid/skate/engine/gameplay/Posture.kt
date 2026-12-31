package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.Range
import kotlinx.serialization.Serializable
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** The body crouches in every posture but [STAND]. */
enum class Posture { STAND, CROUCH, SLIDE, CRAWL }

/** Speeds in m/s, times in seconds, heights in metres above the feet. */
@Serializable
data class PostureTuning(
    /** Crouch pressed from this speed slides instead of crouching. */
    @field:Range(min = 0.0) var slideMinSpeed: Float = 4.5f,
    /** Crouch pressed this long before landing slides on landing. */
    @field:Range(min = 0.0) var slideBufferTime: Float = 0.15f,
    /** Added to the run-up's speed as the slide starts, up to [slideMaxSpeed]. */
    @field:Range(min = 0.0) var slideBoost: Float = 1.5f,
    @field:Range(min = 0.0) var slideMaxSpeed: Float = 10f,
    /** Braking while sliding, in m/s². */
    @field:Range(min = 0.0) var slideFriction: Float = 5f,
    @field:Range(min = 0.0) var slideEndSpeed: Float = 2f,
    @field:Range(min = 0.0) var slideMaxTime: Float = 1.2f,
    /** How fast the stick bends the slide, in radians per second. */
    @field:Range(min = 0.0) var slideSteer: Float = 1.5f,
    /** Under a ceiling lower than this the crouched character crawls. */
    @field:Range(min = 0.0) var crawlClearance: Float = 1.3f,
    @field:Range(min = 0.0, max = 1.0) var crawlSpeedScale: Float = 0.35f,
    /** On ground narrower than this (a beam, a rail) the character balances. */
    @field:Range(min = 0.0) var balanceMaxWidth: Float = 0.5f,
    /** Top speed while balancing; it never runs. */
    @field:Range(min = 0.0) var balanceSpeed: Float = 1.8f,
)

/** Pure posture rules, shared by [LocomotionStep] and its tests. */
object PostureMath {

    /**
     * The next posture from the component's current one and the input's crouch and [CharacterInput.overheadClearance]
     * (NaN: nothing within the probe). The body's own crouch is not an input: the posture asks the body to crouch, and
     * a body that cannot stand up yet stays down by itself.
     */
    fun next(c: LocomotionComponent, input: CharacterInput, crouchPressed: Boolean, airborne: Boolean): Posture {
        val t = c.postureTuning
        val overhead = input.overheadClearance
        val low = !overhead.isNaN() && overhead < t.crawlClearance
        val sliding = c.posture == Posture.SLIDE && c.postureTime < t.slideMaxTime && c.speed > t.slideEndSpeed
        val slides = crouchPressed && c.posture == Posture.STAND && c.speed >= t.slideMinSpeed
        return when {
            !input.grounded || airborne -> Posture.STAND
            sliding || slides -> Posture.SLIDE
            else -> settle(input.crouch || low, low)
        }
    }

    private fun settle(down: Boolean, low: Boolean) = when {
        !down -> Posture.STAND
        low -> Posture.CRAWL
        else -> Posture.CROUCH
    }

    fun slideEntrySpeed(speed: Float, t: PostureTuning): Float =
        maxOf(speed, minOf(speed + t.slideBoost, t.slideMaxSpeed))

    /** [heading] turned toward [wanted] (both horizontal) by at most [maxTurn] radians, in place. */
    fun steer(heading: Vector3f, wanted: Vector3f, maxTurn: Float): Vector3f {
        if (wanted.lengthSquared() < 1e-8f || heading.lengthSquared() < 1e-8f) return heading
        val from = atan2(heading.x, heading.z)
        var delta = atan2(wanted.x, wanted.z) - from
        while (delta > Math.PI) delta -= (2 * Math.PI).toFloat()
        while (delta < -Math.PI) delta += (2 * Math.PI).toFloat()
        val yaw = from + if (abs(delta) <= maxTurn) delta else Math.copySign(maxTurn, delta)
        return heading.set(sin(yaw), 0f, cos(yaw))
    }

    fun balances(grounded: Boolean, posture: Posture, groundWidth: Float, t: PostureTuning): Boolean =
        grounded && posture == Posture.STAND && !groundWidth.isNaN() && groundWidth < t.balanceMaxWidth

    /** Clip key for the animation map; null standing. */
    fun animationKey(posture: Posture, moving: Boolean, balancing: Boolean = false): String? = when (posture) {
        Posture.STAND -> if (balancing) BALANCE else null
        Posture.CROUCH -> if (moving) CROUCH_WALK else CROUCH_IDLE
        Posture.SLIDE -> Posture.SLIDE.name
        Posture.CRAWL -> Posture.CRAWL.name
    }

    const val CROUCH_IDLE = "CROUCH_IDLE"
    const val CROUCH_WALK = "CROUCH_WALK"
    const val BALANCE = "BALANCE"
}
