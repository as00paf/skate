package com.pafoid.skate.engine.gameplay.weapons

import org.joml.Vector3f
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * How a thrown thing bounces, rolls and comes to rest. No engine references. One rolling along the ground sinks a
 * little each step and its flight ray runs beside the ground, so the flight also looks just under it, less than [SKIN]
 * down.
 */
object ProjectileMotion {
    /** Metres a bouncing projectile keeps off surfaces, so it never starts a step inside one. */
    const val SKIN = 0.06f

    /** m/s into the surface under which it stops bouncing and rolls. */
    const val REST_SPEED = 0.6f
    private const val BOUNCE_GRIP = 0.25f
    private const val ROLL_DRAG = 4f
    private const val VERTICAL = 1e-6f

    /** Turns [velocity] off a surface with this [normal]; one that already leaves it is unchanged. */
    fun bounce(velocity: Vector3f, normal: Vector3f, bounciness: Float, dt: Float) {
        val into = -velocity.dot(normal)
        if (into <= 0f) return
        velocity.fma(into, normal)
        if (into < REST_SPEED) {
            velocity.mul(exp(-ROLL_DRAG * dt))
        } else {
            velocity.mul(1f - BOUNCE_GRIP).fma(into * bounciness, normal)
        }
    }

    /** [direction] turned [degrees] towards the sky; unchanged when it is vertical. */
    fun lifted(direction: Vector3f, degrees: Float): Vector3f {
        val up = Vector3f(0f, 1f, 0f).fma(-direction.y, direction)
        if (degrees == 0f || up.lengthSquared() < VERTICAL) return Vector3f(direction)
        val angle = Math.toRadians(degrees.toDouble()).toFloat()
        return Vector3f(direction).mul(cos(angle)).fma(sin(angle), up.normalize()).normalize()
    }
}
