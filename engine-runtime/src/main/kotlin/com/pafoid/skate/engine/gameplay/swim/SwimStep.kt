package com.pafoid.skate.engine.gameplay.swim

import com.pafoid.skate.engine.ecs.components.SwimComponent
import org.joml.Vector2f
import org.joml.Vector3f
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sqrt

/** [NONE]: not swimming, locomotion moves the character. */
enum class SwimState { NONE, TREAD, SURFACE_SWIM, DIVE, UNDER_IDLE, UNDER_SWIM, SURFACING,

    /** A running jump into deep water: follows the dive-in clip's arc, then treads or swims under. */
    DIVE_IN;

    val underwater: Boolean get() = this == DIVE || this == UNDER_IDLE || this == UNDER_SWIM
    val atSurface: Boolean get() = this == TREAD || this == SURFACE_SWIM || this == SURFACING
}

class SwimWater {
    var present = false
    /** 0 dry .. 1 fully under, along the body's height. */
    var fraction = 0f
    /** Metres; negative above the surface. */
    var headDepth = 0f
    /** World XZ, m/s. */
    val flow = Vector3f()
    /** Metres, surface to bottom; infinite when unknown. */
    var depth = Float.POSITIVE_INFINITY
    var surfaceY = 0f

    fun set(
        present: Boolean, fraction: Float, headDepth: Float, flow: Vector3f? = null,
        depth: Float = Float.POSITIVE_INFINITY, surfaceY: Float = 0f,
    ): SwimWater {
        this.present = present
        this.fraction = fraction
        this.headDepth = headDepth
        if (flow != null) this.flow.set(flow) else this.flow.zero()
        this.depth = depth
        this.surfaceY = surfaceY
        return this
    }
}

/** The existing walking actions. */
data class SwimInput(
    val move: Vector2f = Vector2f(),
    val sprint: Boolean = false,
    /** Rises underwater. */
    val jumpHeld: Boolean = false,
    /** At the surface: a hop, when no edge was climbed. */
    val jumpPressed: Boolean = false,
    /** Dives at the surface, sinks underwater. */
    val crouchHeld: Boolean = false,
    /** Pitch included: underwater, the stick swims along it. */
    val cameraForward: Vector3f = Vector3f(0f, 0f, -1f),
    val cameraRight: Vector3f = Vector3f(1f, 0f, 0f),
    /** Not riding, no parkour move. */
    val allowed: Boolean = true,
    /** A running jump that falls into deep water dives in. */
    val bodyVelocity: Vector3f = Vector3f(),
)

data class SwimMotion(
    val state: SwimState,
    /** Flow included; null when not swimming. */
    val velocity: Vector3f? = null,
    /** Radians, 0 = +Z; NaN keeps it. */
    val targetYaw: Float = Float.NaN,
    val yawRate: Float = 0f,
    /** Degrees, + nose up. */
    val pitch: Float = 0f,
    /** Share of the state's top speed, for blends. */
    val speed: Float = 0f,
    val changed: Boolean = false,
)

/**
 * - Surface: the stick swims camera-relative on the water plane; crouch, or looking down past `diveLookPitch` while
 *   swimming forward, dives.
 * - Underwater: the stick swims where the camera looks; jump rises and crouch sinks on top of it.
 * - The gap between `enterFraction` and `exitFraction` lets a swimmer wade out up a rising floor without flickering.
 * - Climbing out at an edge is traversal's, not a hop.
 */
object SwimStep {

    fun update(c: SwimComponent, input: SwimInput, water: SwimWater, dt: Float): SwimMotion {
        val before = c.state
        val next = transition(c, input, water)
        if (next != before) {
            c.state = next
            c.time = 0f
        } else {
            c.time += dt
        }
        if (next == SwimState.NONE) {
            c.velocity.zero()
            c.pitch = 0f
            return SwimMotion(SwimState.NONE, changed = next != before)
        }

        if (next == SwimState.DIVE_IN) {
            if (next != before) c.diveYaw = atan2(input.bodyVelocity.x, input.bodyVelocity.z)
            SwimDive.velocity(c.diveClip ?: SwimDive.FALLBACK, c.time, dt, c.diveYaw, c.velocity)
        }
        val target = if (next == SwimState.DIVE_IN) Vector3f(c.velocity) else targetVelocity(c, input)
        if (next != SwimState.DIVE_IN) approach(c.velocity, target, c.acceleration * dt)
        if (next.atSurface) {
            if (input.jumpPressed && c.hopLeft <= 0f) c.hopLeft = c.hopTime
            c.velocity.y = surfaceHold(c, water)
            if (c.hopLeft > 0f) {
                c.velocity.y = c.hopSpeed
                c.hopLeft -= dt
            }
        } else {
            c.hopLeft = 0f
        }
        if (next == SwimState.DIVE) c.velocity.y = -c.diveDepth / c.diveTime.coerceAtLeast(MIN_TIME)

        val wantPitch = when {
            next == SwimState.DIVE -> DIVE_PITCH
            next.underwater || next == SwimState.DIVE_IN -> pitchOf(c.velocity)
            else -> 0f
        }
        c.pitch += (wantPitch - c.pitch) * (c.turnRate * dt).coerceIn(0f, 1f)

        val out = Vector3f(c.velocity)
        if (c.followFlow) out.add(water.flow.x, 0f, water.flow.z)
        val horizontal = Vector2f(target.x, target.z)
        val yaw = if (horizontal.length() > HEADING_SPEED) atan2(horizontal.x, horizontal.y) else Float.NaN
        val top = topSpeed(c, next, input.sprint)
        return SwimMotion(
            state = next, velocity = out, targetYaw = yaw, yawRate = c.turnRate, pitch = c.pitch,
            speed = if (top > 0f) (c.velocity.length() / top).coerceIn(0f, 1f) else 0f, changed = next != before,
        )
    }

    private fun transition(c: SwimComponent, input: SwimInput, water: SwimWater): SwimState {
        val s = c.state
        if (!input.allowed || !water.present) return SwimState.NONE
        if (s == SwimState.NONE) {
            if (divesIn(c, input, water)) return SwimState.DIVE_IN
            if (water.fraction < c.enterFraction) return SwimState.NONE
            return if (water.headDepth > 0f) SwimState.UNDER_IDLE else SwimState.TREAD
        }
        val moving = moving(c, input)
        if (s == SwimState.DIVE_IN) {
            if (c.time < SwimDive.length(c.diveClip ?: SwimDive.FALLBACK)) return SwimState.DIVE_IN
            return if (water.headDepth > 0f) under(moving) else SwimState.TREAD
        }
        if (water.fraction < c.exitFraction) return SwimState.NONE
        return when (s) {
            SwimState.TREAD, SwimState.SURFACE_SWIM -> when {
                input.crouchHeld || (moving && input.move.y > 0f && lookPitch(input) < -c.diveLookPitch) -> SwimState.DIVE
                moving -> SwimState.SURFACE_SWIM
                else -> SwimState.TREAD
            }
            SwimState.DIVE -> if (c.time >= c.diveTime) under(moving) else SwimState.DIVE
            SwimState.UNDER_IDLE, SwimState.UNDER_SWIM ->
                if (water.headDepth <= 0f && c.velocity.y >= 0f && !input.crouchHeld) SwimState.SURFACING else under(moving)
            SwimState.SURFACING -> when {
                input.crouchHeld -> SwimState.DIVE
                c.time >= c.surfacingTime -> if (moving) SwimState.SURFACE_SWIM else SwimState.TREAD
                else -> SwimState.SURFACING
            }
            SwimState.NONE, SwimState.DIVE_IN -> s
        }
    }

    /** A board floats, so its rider is never chest deep: the feet test uses [RIDE_IN_MARGIN] instead. */
    fun ridesIntoDeepWater(c: SwimComponent, feetAboveSurface: Float, depth: Float): Boolean =
        feetAboveSurface < RIDE_IN_MARGIN && depth >= c.bodyHeight * c.enterFraction

    fun divesIn(c: SwimComponent, input: SwimInput, water: SwimWater): Boolean {
        val v = input.bodyVelocity
        return water.fraction > 0f && water.depth >= c.diveInMinDepth &&
            Vector2f(v.x, v.z).length() >= c.diveInMinSpeed && v.y <= -c.diveInMinFall
    }

    private fun under(moving: Boolean) = if (moving) SwimState.UNDER_SWIM else SwimState.UNDER_IDLE

    private fun moving(c: SwimComponent, input: SwimInput): Boolean = input.move.length() > c.moveDeadZone

    /** Degrees, + up. */
    fun lookPitch(input: SwimInput): Float {
        val f = input.cameraForward
        val len = f.length()
        return if (len < 1e-5f) 0f else Math.toDegrees(asin((f.y / len).coerceIn(-1f, 1f)).toDouble()).toFloat()
    }

    /**
     * The surface hold and the dive set Y themselves. Underwater it follows the view, pitch included; jump and crouch
     * add straight up and down.
     */
    fun targetVelocity(c: SwimComponent, input: SwimInput): Vector3f {
        val stick = Vector2f(input.move).let { if (it.length() > 1f) it.normalize() else it }
        val active = stick.length() > c.moveDeadZone
        val state = c.state
        val speed = topSpeed(c, state, input.sprint)
        if (!state.underwater) {
            if (!active) return Vector3f()
            val forward = flat(input.cameraForward)
            val right = flat(input.cameraRight)
            return forward.mul(stick.y).add(right.mul(stick.x)).let { if (it.length() > 1f) it.normalize() else it }.mul(speed)
        }
        val forward = Vector3f(input.cameraForward).let { if (it.length() > 1e-5f) it.normalize() else Vector3f(0f, 0f, -1f) }
        val right = flat(input.cameraRight)
        val v = Vector3f()
        if (active) v.add(forward.mul(stick.y)).add(right.mul(stick.x)).let { if (it.length() > 1f) it.normalize() }
        v.mul(speed)
        val vertical = (if (input.jumpHeld) 1f else 0f) - (if (input.crouchHeld) 1f else 0f)
        val maxVertical = maxOf(speed, c.verticalSpeed)
        v.y = when {
            vertical != 0f -> (v.y + vertical * c.verticalSpeed).coerceIn(-maxVertical, maxVertical)
            active -> v.y
            else -> c.neutralDrift
        }
        return v
    }

    /** Capped at `verticalSpeed`. */
    fun surfaceHold(c: SwimComponent, water: SwimWater): Float {
        val error = water.headDepth + c.surfaceHeadHeight
        return (error * c.surfaceSpring).coerceIn(-c.verticalSpeed, c.verticalSpeed)
    }

    fun topSpeed(c: SwimComponent, state: SwimState, sprint: Boolean): Float = when {
        state.underwater -> if (sprint) c.underSprintSpeed else c.underSpeed
        else -> if (sprint) c.surfaceSprintSpeed else c.surfaceSpeed
    }

    /** Degrees, + up; 0 when too slow to have a direction. */
    fun pitchOf(v: Vector3f): Float {
        val len = v.length()
        if (len < HEADING_SPEED) return 0f
        return Math.toDegrees(asin((v.y / len).coerceIn(-1f, 1f)).toDouble()).toFloat().coerceIn(-MAX_PITCH, MAX_PITCH)
    }

    private fun flat(v: Vector3f): Vector3f {
        val f = Vector3f(v.x, 0f, v.z)
        return if (f.length() < 1e-5f) f else f.normalize()
    }

    private fun approach(v: Vector3f, target: Vector3f, step: Float) {
        val dx = target.x - v.x
        val dy = target.y - v.y
        val dz = target.z - v.z
        val d = sqrt(dx * dx + dy * dy + dz * dz)
        if (d <= step || d < 1e-6f) v.set(target) else v.add(dx / d * step, dy / d * step, dz / d * step)
    }

    /** Degrees. */
    const val DIVE_PITCH = -60f
    const val MAX_PITCH = 80f
    private const val HEADING_SPEED = 0.2f
    /** Metres: the board's deck height and some. */
    const val RIDE_IN_MARGIN = 0.35f
    private const val MIN_TIME = 0.05f
}
