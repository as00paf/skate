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
    /** Degrees per second with the gamepad's right stick pushed all the way. */
    @Range(min = 0.0) var stickLookSpeed: Float = 120f,
    /** Metres kept above the terrain while flying; 0 lets the camera go through it. Water does not count as ground. */
    @Range(min = 0.0) var groundClearance: Float = 2f,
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

    fun look(transform: Transform, dx: Float, dy: Float): Boolean =
        rotate(transform, dx * lookSensitivity, dy * lookSensitivity)

    /** [x] (right) and [y] (down) are -1..1 stick inputs. Returns true if it turned. */
    fun turn(transform: Transform, x: Float, y: Float, dt: Float): Boolean {
        val degrees = CameraMotion.step(stickLookSpeed, dt)
        return rotate(transform, x * degrees, y * degrees)
    }

    private fun rotate(transform: Transform, yaw: Float, pitch: Float): Boolean {
        if (yaw == 0f && pitch == 0f) return false
        transform.rotation.y += yaw
        transform.rotation.x = (transform.rotation.x + pitch).coerceIn(-FREE_FLY_MAX_PITCH, FREE_FLY_MAX_PITCH)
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
