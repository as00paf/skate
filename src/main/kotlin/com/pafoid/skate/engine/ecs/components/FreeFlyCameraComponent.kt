package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.utils.CameraMotion
import kotlinx.serialization.Serializable
import org.joml.Vector3f
import kotlin.math.cos
import kotlin.math.sin

/** Uses the camera rotation convention of [Transform.lookAt] (+X pitch looks down, +Y yaw turns right). */
@Serializable
class FreeFlyCameraComponent(
    /** World units per second. */
    @Range(min = 0.0) var speed: Float = 8f,
    @Range(min = 1.0) var fastMultiplier: Float = 4f,
    /** Degrees per mouse pixel (same as the editor camera's mouse look). */
    @Range(min = 0.0) var lookSensitivity: Float = 0.1f,
) : Component() {

    /** [right], [forward] and [up] are -1..1 inputs. Returns true if it moved. */
    fun fly(transform: Transform, right: Float, forward: Float, up: Float, fast: Boolean, dt: Float): Boolean {
        if (right == 0f && forward == 0f && up == 0f) return false
        val distance = CameraMotion.step(if (fast) speed * fastMultiplier else speed, dt)
        val move = freeFlyForward(transform.rotation).mul(forward)
            .add(freeFlyRight(transform.rotation).mul(right))
            .add(0f, up, 0f)
        if (move.lengthSquared() > 1f) move.normalize()
        transform.translation.add(move.mul(distance))
        return true
    }

    fun look(transform: Transform, dx: Float, dy: Float): Boolean {
        if (dx == 0f && dy == 0f) return false
        transform.rotation.y += dx * lookSensitivity
        transform.rotation.x = (transform.rotation.x + dy * lookSensitivity).coerceIn(-FREE_FLY_MAX_PITCH, FREE_FLY_MAX_PITCH)
        return true
    }
}

const val FREE_FLY_MAX_PITCH = 89f

/** Unit view direction for Euler [rotation] in degrees (what the camera manager renders towards). */
fun freeFlyForward(rotation: Vector3f): Vector3f {
    val p = Math.toRadians(rotation.x.toDouble())
    val y = Math.toRadians(rotation.y.toDouble())
    return Vector3f((cos(p) * sin(y)).toFloat(), (-sin(p)).toFloat(), (-cos(p) * cos(y)).toFloat())
}

/** Unit horizontal right vector for Euler [rotation] in degrees. */
fun freeFlyRight(rotation: Vector3f): Vector3f {
    val y = Math.toRadians(rotation.y.toDouble())
    return Vector3f(cos(y).toFloat(), 0f, sin(y).toFloat())
}
