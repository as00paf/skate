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
    /** The player's camera settings (see [FollowCameraSettings]); the defaults keep the authored camera. */
    val settings: CameraSettings = CameraSettings.DEFAULT,
    /** A first-person camera falls with it. */
    val dead: Boolean = false,
    /** Radians per second, + the way [yaw] grows. */
    val turnRate: Float = 0f,
    /** The bars he hangs from, metres above [position]: the camera stays under them. Null when he holds none. */
    val barsHeight: Float? = null,
    /** While he hangs from a ledge or swings, the middle of his body from [position]: the camera aims there. */
    val bodyMiddle: Vector3f? = null,
    /** From [position], in world axes: a first-person camera stays ahead of them. Null without a skeleton. */
    val eyes: Vector3f? = null,
    /** He hangs round a corner: the camera swings behind him however far he turned, and if he stops. */
    val behindCorner: Boolean = false,
)

/** Null where there is no water. */
fun interface WaterSurface {
    fun surfaceAt(x: Float, z: Float): Float?
}

/** Hit fraction 0..1, or null when clear. */
fun interface SphereProbe {
    fun cast(from: Vector3f, to: Vector3f, radius: Float): Float?

    /** As [cast], for what may pull the camera in: it leaves out what the camera only ducks under. */
    fun arm(from: Vector3f, to: Vector3f, radius: Float): Float? = cast(from, to, radius)

    /** The same fraction for a sphere rising to a ceiling the camera should duck under. */
    fun ceiling(from: Vector3f, to: Vector3f, radius: Float): Float? = null

    /** As [ceiling], for monkey bars, which the camera ducks under at any height. */
    fun monkeyBars(from: Vector3f, to: Vector3f, radius: Float): Float? = null
}

/** The arm length the target's settings ask for: the preset's or the component's, scaled. */
fun wantedDistance(camera: FollowCameraComponent, target: FollowTarget): Float {
    val authored = target.preset?.takeIf { camera.usePlayerPresets }?.distance ?: camera.distance
    return authored * target.settings.distanceScale.coerceAtLeast(0f)
}

/** The pivot height the target's settings ask for: the swim, preset or component height, raised by the offset. */
fun wantedHeight(camera: FollowCameraComponent, target: FollowTarget): Float = when {
    target.swimming -> camera.swimPivotHeight
    else -> target.preset?.takeIf { camera.usePlayerPresets }?.height ?: camera.pivotHeight
} + target.settings.heightOffset

private fun wantedAim(camera: FollowCameraComponent, target: FollowTarget): Vector3f {
    val middle = target.bodyMiddle ?: return Vector3f()
    return Vector3f(middle).sub(0f, wantedHeight(camera, target) - target.settings.heightOffset, 0f)
}

object FollowCameraRig {
    /** Degrees a second, round to behind him when he hangs the other way. */
    private const val MAX_CORNER_TURN = 170f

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

    /**
     * When the player's [FollowTarget.settings] change, the arm and pivot go to the new distance and height at once
     * instead of easing, so a change made in the pause menu shows behind it. Under a low ceiling, or the bars the
     * target hangs from, the camera ducks below that pose ([CameraDuck]).
     */
    fun update(camera: FollowCameraComponent, target: FollowTarget, dt: Float, probe: SphereProbe?, out: Transform, water: WaterSurface? = null) {
        val s = camera.state
        val step = CameraMotion.clampDt(dt)
        val wantDistance = wantedDistance(camera, target)
        val wantHeight = wantedHeight(camera, target)
        val settingsChanged = s.cameraSettings != target.settings
        s.cameraSettings = target.settings
        val jump = !s.initialized || settingsChanged
        val (wantMinPitch, wantMaxPitch) = pitchLimits(camera, target)

        if (!s.initialized) {
            start(camera, target)
        } else {
            if (settingsChanged) {
                s.pivot.y += wantHeight - s.pivotHeight
                s.distance = wantDistance
                s.pivotHeight = wantHeight
                s.armLength = wantDistance
            }
            val preset = ease(camera.presetSharpness, step)
            s.distance += (wantDistance - s.distance) * preset
            s.pivotHeight += (wantHeight - s.pivotHeight) * preset
            s.minPitch += (wantMinPitch - s.minPitch) * preset
            s.maxPitch += (wantMaxPitch - s.maxPitch) * preset
            s.pitch = s.pitch.coerceIn(s.minPitch, maxOf(s.minPitch, s.maxPitch))
            s.aim.lerp(wantedAim(camera, target), ease(camera.bodyAimSharpness, step))
            s.pivot.lerp(s.pivotOver(target.position), ease(camera.followSharpness, step))
        }

        if (target.look.x != 0f || target.look.y != 0f) look(camera, target) else autoAlign(camera, target, step)
        ChaseView.update(camera, target, step)

        val duck = s.duck
        duck.update(camera, target, probe, jump, step)
        val pitch = s.pitch - duck.pitchDrop
        val allowed = if (camera.collision && probe != null) {
            val from = Vector3f(s.pivot).sub(0f, duck.sweptPivotDrop, 0f)
            val sweptForward = freeFlyForward(Vector3f(s.pitch - duck.sweptPitchDrop, s.viewYaw, 0f))
            val wanted = Vector3f(from).fma(-s.distance, sweptForward)
            SpringArm.clampedLength(s.distance, probe.arm(from, wanted, camera.probeRadius), camera.minDistance)
        } else s.distance
        s.armLength = SpringArm.smoothed(s.armLength, allowed, camera.returnSharpness, step)

        s.time += step
        s.trauma = CameraShake.decay(s.trauma, camera.shakeDecay, step)
        val shake = CameraShake.offset(s.trauma, s.time, camera.shakeFrequency, camera.shakeMaxOffset)
        val forward = freeFlyForward(Vector3f(pitch, s.viewYaw, 0f))
        out.translation.set(s.pivot).sub(0f, duck.pivotDrop, 0f).sub(forward.mul(s.armLength)).add(shake)
        keepOutOfWater(camera, target, out.translation, water, step)
        val roll = CameraShake.roll(s.trauma, s.time, camera.shakeFrequency, camera.shakeMaxRoll)
        out.rotation.set(pitch, s.viewYaw + ChaseView.cornerTurn(s), roll)
    }

    private fun start(camera: FollowCameraComponent, target: FollowTarget) {
        val s = camera.state
        val (minPitch, maxPitch) = pitchLimits(camera, target)
        s.initialized = true
        s.yaw = yawBehind(target.yaw)
        s.minPitch = minPitch
        s.maxPitch = maxPitch
        s.pitch = camera.clampPitch(camera.pitch).coerceIn(minPitch, maxPitch)
        s.distance = wantedDistance(camera, target)
        s.armLength = s.distance
        s.pivotHeight = wantedHeight(camera, target)
        s.aim.set(wantedAim(camera, target))
        s.pivot.set(s.pivotOver(target.position))
        s.idle = 0f
        s.time = 0f
        s.waterLift = 0f
        ChaseView.reset(camera, target)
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
        val lifted = position.y + s.waterLift
        position.y = outOfBand(lifted, surface, above, camera.waterBand)
        s.waterLift = position.y - (lifted - s.waterLift)
    }

    /** The player's look input, inverted per axis by the target's settings. */
    private fun look(camera: FollowCameraComponent, target: FollowTarget) {
        val s = camera.state
        val lookX = if (target.settings.invertX) -target.look.x else target.look.x
        val lookY = if (target.settings.invertY) -target.look.y else target.look.y
        s.yaw += lookX * camera.orbitSensitivity
        s.pitch = (s.pitch + lookY * camera.orbitSensitivity).coerceIn(s.minPitch, maxOf(s.minPitch, s.maxPitch))
        s.idle = 0f
    }

    private fun autoAlign(camera: FollowCameraComponent, target: FollowTarget, dt: Float) {
        val s = camera.state
        s.idle += dt
        if (!camera.autoAlign || s.idle < camera.autoAlignDelay) return
        val behind = deltaDegrees(s.yaw, yawBehind(target.yaw))
        val stays = target.speed < camera.autoAlignMinSpeed || abs(behind) > camera.autoAlignMaxAngle
        if (stays && !target.behindCorner) return
        val k = CameraMotion.smoothing(camera.autoAlignSharpness, dt)
        val farthest = if (target.behindCorner) MAX_CORNER_TURN * dt else Float.POSITIVE_INFINITY
        s.yaw += (behind * k).coerceIn(-farthest, farthest)
        s.pitch += (camera.clampPitch(camera.pitch) - s.pitch) * k
    }
}
