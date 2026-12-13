package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.utils.CameraMotion
import org.joml.Vector3f

object FirstPersonCameraRig {

    fun eye(camera: FirstPersonCameraComponent, target: FollowTarget, dest: Vector3f = Vector3f(), yaw: Float = target.yaw): Vector3f {
        val forward = MotionMath.directionOfYaw(yaw)
        return dest.set(target.position).add(0f, camera.eyeHeight, 0f).fma(camera.forwardOffset, forward)
    }

    /** Edit mode, a paused Play, a settings edit. */
    fun snap(camera: FirstPersonCameraComponent, target: FollowTarget, out: Transform) {
        camera.state.initialized = false
        update(camera, target, 0f, out)
    }

    /** Sharpness <= 0 snaps. With [steering] the look input also turns the heading, which the view takes at once. */
    fun update(
        camera: FirstPersonCameraComponent,
        target: FollowTarget,
        dt: Float,
        out: Transform,
        looking: Boolean = false,
        steering: Boolean = false,
    ) {
        val s = camera.state
        val minPitch = camera.minPitch
        val maxPitch = maxOf(camera.minPitch, camera.maxPitch)
        val snapping = !s.initialized || camera.followSharpness <= 0f
        if (!s.initialized) {
            s.lookYaw = target.yaw
            s.lookPitch = camera.pitch.coerceIn(minPitch, maxPitch)
        }
        if (looking) {
            val sens = camera.lookSensitivity
            val dy = target.look.y * sens * if (camera.invertY) -1f else 1f
            s.lookPitch = (s.lookPitch + dy).coerceIn(minPitch, maxPitch)
            s.lookYaw = if (steering) lookYaw(s.lookYaw, target.look.x * sens) else target.yaw
        } else {
            s.lookYaw = target.yaw
            s.lookPitch = camera.pitch.coerceIn(minPitch, maxPitch)
        }
        val heading = if (looking && steering) s.lookYaw else target.yaw
        val eye = eye(camera, target, yaw = heading)
        val yaw = FollowCameraRig.yawBehind(heading)
        if (snapping) {
            s.initialized = true
            s.position.set(eye)
            s.yaw = yaw
        } else {
            val t = CameraMotion.smoothing(camera.followSharpness, dt)
            s.position.lerp(eye, t)
            val delta = Math.toDegrees(MotionMath.wrapAngle(Math.toRadians((yaw - s.yaw).toDouble()).toFloat()).toDouble()).toFloat()
            // A look turn is taken at once: easing it would make the mouse feel heavy.
            s.yaw += if (looking && steering) delta else delta * t
        }
        out.translation.set(s.position)
        out.rotation.set(if (looking) s.lookPitch else camera.pitch, s.yaw, 0f)
    }

    /** Radians, 0 = +Z, wrapped to -PI..PI. */
    fun lookYaw(yaw: Float, degrees: Float): Float =
        MotionMath.wrapAngle(yaw - Math.toRadians(degrees.toDouble()).toFloat())
}
