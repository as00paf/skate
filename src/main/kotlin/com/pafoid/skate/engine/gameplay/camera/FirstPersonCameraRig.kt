package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.utils.CameraMotion
import org.joml.Vector3f

/** Pose maths of [FirstPersonCameraComponent], without GL or physics. */
object FirstPersonCameraRig {

    /** Eye point for [target]: [FirstPersonCameraComponent.eyeHeight] up, [FirstPersonCameraComponent.forwardOffset] ahead. */
    fun eye(camera: FirstPersonCameraComponent, target: FollowTarget, dest: Vector3f = Vector3f(), yaw: Float = target.yaw): Vector3f {
        val forward = MotionMath.directionOfYaw(yaw)
        return dest.set(target.position).add(0f, camera.eyeHeight, 0f).fma(camera.forwardOffset, forward)
    }

    /** Puts [camera] on the eye pose of [target] at once (edit mode, a paused Play, a settings edit) and writes [out]. */
    fun snap(camera: FirstPersonCameraComponent, target: FollowTarget, out: Transform) {
        camera.state.initialized = false
        update(camera, target, 0f, out)
    }

    /**
     * Advances [camera] by [dt] seconds toward the eye pose of [target] and writes it to [out]; sharpness <= 0 snaps.
     *
     * [looking] (GPL-73): the target's look input ([FollowTarget.look], degrees: x turns right, y looks down) pitches the
     * camera within its limits; with [steering] it also turns the look heading, which the view takes at once (the body
     * follows it through its aim). Without [steering] the heading stays the body's.
     */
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

    /** [yaw] (radians, 0 = +Z) turned right by [degrees], wrapped to -PI..PI. */
    fun lookYaw(yaw: Float, degrees: Float): Float =
        MotionMath.wrapAngle(yaw - Math.toRadians(degrees.toDouble()).toFloat())
}
