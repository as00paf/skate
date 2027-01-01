package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.utils.CameraMotion
import org.joml.Quaternionf
import org.joml.Vector3f

private const val EYE_CLEARANCE = 0.1f

/** About the radius of a character's body: the camera stays on this side of a wall he stands against. */
private const val MAX_AHEAD = 0.45f

object FirstPersonCameraRig {

    fun eye(camera: FirstPersonCameraComponent, target: FollowTarget, dest: Vector3f = Vector3f(), yaw: Float = target.yaw): Vector3f {
        val forward = MotionMath.directionOfYaw(yaw)
        val lying = minOf(camera.deathEyeHeight, camera.eyeHeight)
        val height = camera.eyeHeight + (lying - camera.eyeHeight) * dropped(camera)
        return dest.set(target.position).add(0f, height, 0f).fma(camera.forwardOffset, forward)
    }

    /** Share of the way down: slow at first, as a fall is. */
    private fun dropped(camera: FirstPersonCameraComponent): Float = camera.state.fall * camera.state.fall

    private fun fall(camera: FirstPersonCameraComponent, dead: Boolean, dt: Float) {
        val s = camera.state
        s.fall = when {
            !dead -> 0f
            camera.deathFallSeconds <= 0f -> 1f
            else -> (s.fall + dt / camera.deathFallSeconds).coerceAtMost(1f)
        }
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
        fall(camera, target.dead, dt)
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
            s.yaw += if (looking && steering) delta else delta * t
        }
        if (!target.dead) aheadOfHead(s.position, target, heading)
        FirstPersonEffects.recoil(camera, looking, dt)
        out.translation.set(s.position)
        val pitch = if (looking) s.aimPitch else camera.pitch
        val roll = camera.deathRoll * dropped(camera) + FirstPersonEffects.shake(camera, out.translation, dt)
        if (roll == 0f) {
            out.rotation.set(pitch, s.yaw, 0f)
        } else {
            out.setOrientation(tilted(pitch, s.yaw, roll))
        }
    }

    /** The easing and a body that leans forward both put the camera inside his head. */
    private fun aheadOfHead(position: Vector3f, target: FollowTarget, heading: Float) {
        val eyes = target.eyes ?: return
        val forward = MotionMath.directionOfYaw(heading)
        val wanted = (eyes.dot(forward) + EYE_CLEARANCE).coerceAtMost(MAX_AHEAD)
        val ahead = position.sub(target.position, Vector3f()).dot(forward)
        if (ahead < wanted) position.fma(wanted - ahead, forward)
    }

    /** A camera's orientation is world to view, so the roll about the view axis comes first. */
    private fun tilted(pitch: Float, yaw: Float, roll: Float): Quaternionf =
        Quaternionf().rotateZ(radians(roll)).rotateX(radians(pitch)).rotateY(radians(yaw))

    private fun radians(degrees: Float): Float = Math.toRadians(degrees.toDouble()).toFloat()

    /** Radians, 0 = +Z, wrapped to -PI..PI. */
    fun lookYaw(yaw: Float, degrees: Float): Float =
        MotionMath.wrapAngle(yaw - Math.toRadians(degrees.toDouble()).toFloat())
}
