package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.deltaDegrees
import com.pafoid.skate.engine.ecs.components.freeFlyForward
import com.pafoid.skate.engine.gameplay.CameraPreset
import com.pafoid.skate.engine.utils.CameraMotion
import org.joml.Vector2f
import org.joml.Vector3f
import kotlin.math.abs

data class FollowTarget(
    /** Feet. */
    val position: Vector3f,
    /** Radians, 0 = +Z. */
    val yaw: Float,
    val speed: Float = 0f,
    /** Degrees this frame (x: turn right, y: look down). */
    val look: Vector2f = Vector2f(),
    val preset: CameraPreset? = null,
    /** The pivot goes to the swim height. */
    val swimming: Boolean = false,
    /** The pitch range widens. */
    val underwater: Boolean = false,
    /** Null: the pivot is above the surface. */
    val headOut: Boolean? = null,
)

/** Null where there is no water. */
fun interface WaterSurface {
    fun surfaceAt(x: Float, z: Float): Float?
}

/** Hit fraction 0..1, or null when clear. */
fun interface SphereProbe {
    fun cast(from: Vector3f, to: Vector3f, radius: Float): Float?
}

object FollowCameraRig {

    /** Degrees, [Transform.lookAt] convention. */
    fun yawBehind(targetYaw: Float): Float = 180f - Math.toDegrees(targetYaw.toDouble()).toFloat()

    /** Edit mode, a paused Play, a settings edit. */
    fun snap(camera: FollowCameraComponent, target: FollowTarget, probe: SphereProbe?, out: Transform, water: WaterSurface? = null) {
        camera.state.initialized = false
        update(camera, target, 0f, probe, out, water)
    }

    fun pitchLimits(camera: FollowCameraComponent, target: FollowTarget): Pair<Float, Float> =
        if (target.underwater) {
            val low = minOf(camera.underwaterMinPitch, camera.pitchMin)
            low to maxOf(low, camera.underwaterMaxPitch, camera.pitchMax)
        } else {
            camera.pitchMin to camera.pitchMax
        }

    /** Above the band when the head is out of the water ([headOut]), below it when under. */
    fun outOfBand(y: Float, surface: Float, headOut: Boolean, band: Float): Float =
        if (headOut) maxOf(y, surface + band) else minOf(y, surface - band)

    /** 0 or less means no easing rather than a frozen camera. */
    private fun ease(sharpness: Float, dt: Float): Float = if (sharpness <= 0f) 1f else CameraMotion.smoothing(sharpness, dt)

    fun update(camera: FollowCameraComponent, target: FollowTarget, dt: Float, probe: SphereProbe?, out: Transform, water: WaterSurface? = null) {
        val s = camera.state
        val step = CameraMotion.clampDt(dt)
        val wantDistance = target.preset?.takeIf { camera.usePlayerPresets }?.distance ?: camera.distance
        val wantHeight = when {
            target.swimming -> camera.swimPivotHeight
            else -> target.preset?.takeIf { camera.usePlayerPresets }?.height ?: camera.pivotHeight
        }
        val desiredPivot = Vector3f(target.position).add(0f, wantHeight, 0f)
        val (wantMinPitch, wantMaxPitch) = pitchLimits(camera, target)

        if (!s.initialized) {
            s.initialized = true
            s.yaw = yawBehind(target.yaw)
            s.pitch = camera.clampPitch(camera.pitch)
            s.distance = wantDistance
            s.pivotHeight = wantHeight
            s.pivot.set(desiredPivot)
            s.armLength = wantDistance
            s.idle = 0f
            s.time = 0f
            s.minPitch = wantMinPitch
            s.maxPitch = wantMaxPitch
            s.pitch = s.pitch.coerceIn(s.minPitch, s.maxPitch)
            s.waterLift = 0f
        } else {
            val preset = ease(camera.presetSharpness, step)
            s.distance += (wantDistance - s.distance) * preset
            s.pivotHeight += (wantHeight - s.pivotHeight) * preset
            s.minPitch += (wantMinPitch - s.minPitch) * preset
            s.maxPitch += (wantMaxPitch - s.maxPitch) * preset
            s.pitch = s.pitch.coerceIn(s.minPitch, maxOf(s.minPitch, s.maxPitch))
            s.pivot.lerp(Vector3f(target.position).add(0f, s.pivotHeight, 0f), ease(camera.followSharpness, step))
        }

        orbit(camera, target, step)

        val forward = freeFlyForward(Vector3f(s.pitch, s.yaw, 0f))
        val wanted = Vector3f(s.pivot).sub(Vector3f(forward).mul(s.distance))
        val allowed = if (camera.collision && probe != null) {
            SpringArm.clampedLength(s.distance, probe.cast(s.pivot, wanted, camera.probeRadius), camera.minDistance)
        } else s.distance
        s.armLength = SpringArm.smoothed(s.armLength, allowed, camera.returnSharpness, step)

        s.time += step
        s.trauma = CameraShake.decay(s.trauma, camera.shakeDecay, step)
        val shake = CameraShake.offset(s.trauma, s.time, camera.shakeFrequency, camera.shakeMaxOffset)

        out.translation.set(s.pivot).sub(forward.mul(s.armLength)).add(shake)
        keepOutOfWater(camera, target, out.translation, water, step)
        out.rotation.set(s.pitch, s.yaw, CameraShake.roll(s.trauma, s.time, camera.shakeFrequency, camera.shakeMaxRoll))
    }

    private fun keepOutOfWater(camera: FollowCameraComponent, target: FollowTarget, position: Vector3f, water: WaterSurface?, dt: Float) {
        val s = camera.state
        val surface = if (camera.waterBand > 0f) water?.surfaceAt(position.x, position.z) else null
        if (surface == null) {
            s.waterLift += (0f - s.waterLift) * ease(camera.followSharpness, dt)
            position.y += s.waterLift
            return
        }
        val above = target.headOut ?: (s.pivot.y >= (water?.surfaceAt(s.pivot.x, s.pivot.z) ?: surface))
        val need = outOfBand(position.y, surface, above, camera.waterBand) - position.y
        s.waterLift += (need - s.waterLift) * ease(camera.followSharpness, dt)
        // The eased push may lag; the band itself is never entered.
        val lifted = position.y + s.waterLift
        position.y = outOfBand(lifted, surface, above, camera.waterBand)
        s.waterLift = position.y - (lifted - s.waterLift)
    }

    private fun orbit(camera: FollowCameraComponent, target: FollowTarget, dt: Float) {
        val s = camera.state
        if (target.look.x != 0f || target.look.y != 0f) {
            s.yaw += target.look.x * camera.orbitSensitivity
            s.pitch = (s.pitch + target.look.y * camera.orbitSensitivity).coerceIn(s.minPitch, maxOf(s.minPitch, s.maxPitch))
            s.idle = 0f
            return
        }
        s.idle += dt
        if (!camera.autoAlign || s.idle < camera.autoAlignDelay || target.speed < camera.autoAlignMinSpeed) return
        val behind = deltaDegrees(s.yaw, yawBehind(target.yaw))
        if (abs(behind) > camera.autoAlignMaxAngle) return
        val k = CameraMotion.smoothing(camera.autoAlignSharpness, dt)
        s.yaw += behind * k
        s.pitch += (camera.clampPitch(camera.pitch) - s.pitch) * k
    }
}
