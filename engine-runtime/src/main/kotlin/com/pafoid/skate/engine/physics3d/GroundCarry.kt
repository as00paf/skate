package com.pafoid.skate.engine.physics3d

import org.joml.Vector3f
import org.joml.Vector3fc
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max

/**
 * Carries a character with the body it stands on. The character's own velocity is relative to [velocity], which the
 * backends add for the step only: the ground's motion at the feet, plus a slip that friction ends when it steps onto
 * ground of another speed, and that stays in the air, so a jump keeps the platform's speed. A loose body lighter than
 * the character, whose [mass] is in kilograms, does not throw it off when it tips.
 */
internal class GroundCarry(private val mass: Float) {
    private val follower = BodyFollower()
    private val groundVelocity = Vector3f()
    private val slip = Vector3f()
    private val total = Vector3f()
    private val direction = Vector3f()
    private val feetBefore = Vector3f()
    private val commanded = Vector3f()
    private val scratch = Vector3f()
    private var stepSeconds = 0f
    private var grounded = false
    private var ground: IRigidBodyHandle? = null
    private var arrived = false
    private var placed = true

    val velocity: Vector3fc get() = total

    /** True on ground that moves and takes the character along: not in the air, nor on a loose body lighter than it. */
    val firm: Boolean get() = follower.body?.let { it.isKinematic || it.mass >= mass } ?: false

    /** Radians about world up that the ground turns in the coming step. */
    var yaw = 0f
        private set

    /** The body the character stands on, when it is one that can move. */
    val body: IRigidBodyHandle? get() = follower.body

    /** True when a body that has yet to move in this step takes [feet] down with it. */
    fun descends(feet: Vector3f): Boolean {
        val body = follower.body?.takeIf { it.movesByVelocity } ?: return false
        body.getCenterOfMassLocation(direction).sub(feet).negate()
        return body.linearVelocity.add(body.angularVelocity.cross(direction)).y < 0f
    }

    /** Forgets the ground and its speed: the character was placed. */
    fun reset() {
        follower.follow(null)
        slip.zero()
        rest()
        grounded = false
        ground = null
        arrived = false
        placed = true
    }

    /** False on still ground: [beforeStep] has nothing to do. */
    val active: Boolean get() = follower.body != null || slip.lengthSquared() > 0f || total.lengthSquared() > 0f

    /**
     * False when nothing carries the character, whose [feet] are where the last step left them. [ahead] when the bodies
     * have yet to move in this step.
     */
    fun beforeStep(feet: Vector3f, dt: Float, ahead: Boolean = true): Boolean {
        follower.displacement(feet, groundVelocity, ahead = if (ahead) dt else 0f).div(dt)
        yaw = 2f * atan2(follower.turn.y, follower.turn.w)
        if (groundVelocity.lengthSquared() > MAX_SPEED * MAX_SPEED) {
            groundVelocity.zero()
            yaw = 0f
        }
        if (!firm) follower.body?.let(groundVelocity::ignoreTipping)
        if (arrived) slip.sub(groundVelocity.x, 0f, groundVelocity.z)
        arrived = false
        if (grounded) brake(dt)
        groundVelocity.add(slip, total)
        feetBefore.set(feet)
        stepSeconds = dt
        return yaw != 0f || total.lengthSquared() > 0f
    }

    /** Turns [own] into the velocity to give the solver, in place; [takeOff] undoes it. */
    fun addTo(own: Vector3f): Vector3f {
        own.add(total, commanded)
        return own.set(commanded)
    }

    /** [body] leaves the world: it must not be asked for its pose again. */
    fun release(body: IRigidBodyHandle) {
        if (body !== ground) return
        slip.add(groundVelocity.x, 0f, groundVelocity.z)
        groundVelocity.zero()
        follower.follow(null)
        ground = null
        grounded = false
    }

    private fun rest() {
        groundVelocity.zero()
        total.zero()
        yaw = 0f
    }

    private fun brake(dt: Float) {
        val speed = slip.length()
        if (speed > 0f) slip.mul(max(0f, speed - GRIP * dt) / speed)
    }

    /**
     * Notes what the character stands on after a step: [body] is null for ground that cannot carry (terrain, another
     * character), and [own] its own velocity. One that was placed keeps standing still where it was put; one that was
     * also given a speed has it in the world, as if it had jumped there. Returns the vertical speed to add to the
     * character's own when it left the ground, else 0.
     */
    fun afterStep(grounded: Boolean, body: IRigidBodyHandle?, own: Vector3f): Float {
        val putDown = placed && own.x * own.x + own.z * own.z < NOISE * NOISE
        placed = false
        if (grounded == this.grounded && body === ground) return 0f
        val lift = if (grounded) 0f else groundVelocity.y
        slip.add(groundVelocity.x, 0f, groundVelocity.z)
        this.grounded = grounded
        ground = body
        follower.follow(body?.takeIf { it.mass > 0f || it.isKinematic })
        arrived = follower.body != null && !putDown
        return lift
    }

    /**
     * After the step, turns the [solved] velocity into the character's own, in place. A wall stops the carry first,
     * and one met in the air ends the kept speed, as floating ([weightless]) does: [feet] tell how far it really went.
     */
    fun takeOff(solved: Vector3f, feet: Vector3f, weightless: Boolean): Vector3f {
        val blocked = blockedSpeed(total, commanded.x - solved.x, commanded.z - solved.z)
        solved.sub(total).fma(blocked, direction)
        if (grounded || slip.lengthSquared() == 0f) return solved
        if (weightless) slip.zero()
        val short = feet.sub(feetBefore, scratch).div(-stepSeconds).add(commanded)
        val lost = blockedSpeed(slip, short.x, short.z)
        if (lost > NOISE) slip.fma(-lost, direction)
        return solved
    }

    private fun blockedSpeed(carry: Vector3f, x: Float, z: Float): Float {
        direction.set(carry.x, 0f, carry.z)
        val speed = direction.length()
        if (speed <= 0f) return 0f
        direction.div(speed)
        return (x * direction.x + z * direction.z).coerceIn(0f, speed)
    }

    private companion object {
        /** Metres per second: ground that went faster was teleported and carries nothing. */
        const val MAX_SPEED = 100f

        /** Metres per second squared: the grip that brings feet to the speed of the ground they step on. */
        const val GRIP = 30f

        const val NOISE = 0.05f
    }
}

/** Leaves of the ground's motion what its centre does: an edge of [body] that tips moves much faster. */
private fun Vector3f.ignoreTipping(body: IRigidBodyHandle) {
    val centre = body.linearVelocity
    val fastest = hypot(centre.x, centre.z)
    val speed = hypot(x, z)
    val k = if (speed > fastest) fastest / speed else 1f
    set(x * k, minOf(y, max(centre.y, 0f)), z * k)
}
