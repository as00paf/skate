package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.utils.CameraMotion
import org.joml.Vector3f
import kotlin.math.atan
import kotlin.math.tan

/** What weapons and explosions do to a first-person view: zoom, recoil and shake. */
object FirstPersonEffects {

    /** Trauma of a blast [distance] metres away: whole inside its [radius], none past the camera's shake range. */
    fun blastShake(camera: FirstPersonCameraComponent, distance: Float, radius: Float): Float {
        val beyond = distance - radius
        return when {
            beyond <= 0f -> camera.explosionShake
            beyond >= camera.explosionShakeRange -> 0f
            else -> camera.explosionShake * (1f - beyond / camera.explosionShakeRange)
        }
    }

    /** At [zoom] 1 the lens gets its own field of view back once, then is left alone. */
    fun zoom(lens: CameraComponent, camera: FirstPersonCameraComponent, zoom: Float) {
        val state = camera.state
        if (zoom != 1f) {
            if (state.authoredFov.isNaN()) state.authoredFov = lens.fov
            lens.fov = zoomedFov(state.authoredFov, zoom)
        } else if (!state.authoredFov.isNaN()) {
            lens.fov = state.authoredFov
            state.authoredFov = Float.NaN
        }
    }

    /** The field of view in degrees that magnifies [fov] by [zoom]. */
    private fun zoomedFov(fov: Float, zoom: Float): Float =
        Math.toDegrees(2.0 * atan(tan(Math.toRadians(fov.toDouble()) / 2.0) / zoom)).toFloat()

    /** Sets the aim pitch this frame shows, never above the look limit, then lets the recoil come back. */
    internal fun recoil(camera: FirstPersonCameraComponent, looking: Boolean, dt: Float) {
        val s = camera.state
        s.kick = if (looking) s.kick.coerceIn(0f, (s.lookPitch - camera.minPitch).coerceAtLeast(0f)) else 0f
        s.aimPitch = s.lookPitch - s.kick
        s.kick -= s.kick * CameraMotion.smoothing(camera.recoilRecovery, dt)
    }

    /** Lets the shake fade by [dt], adds its offset to [position] and returns its roll in degrees. */
    internal fun shake(camera: FirstPersonCameraComponent, position: Vector3f, dt: Float): Float {
        val s = camera.state
        s.trauma = CameraShake.decay(s.trauma, camera.shakeDecay, dt)
        s.shakeTime = if (s.trauma > 0f) s.shakeTime + CameraMotion.clampDt(dt) else 0f
        position.add(CameraShake.offset(s.trauma, s.shakeTime, camera.shakeFrequency, camera.shakeMaxOffset))
        return CameraShake.roll(s.trauma, s.shakeTime, camera.shakeFrequency, camera.shakeMaxRoll)
    }
}
