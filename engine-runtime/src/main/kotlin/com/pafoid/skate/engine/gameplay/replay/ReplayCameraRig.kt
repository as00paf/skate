package com.pafoid.skate.engine.gameplay.replay

import com.pafoid.skate.engine.ecs.components.deltaDegrees
import com.pafoid.skate.engine.ecs.components.freeFlyForward
import com.pafoid.skate.engine.ecs.components.freeFlyRight
import com.pafoid.skate.engine.gameplay.camera.CameraSettings
import com.pafoid.skate.engine.gameplay.camera.FollowCameraRig
import com.pafoid.skate.engine.utils.CameraMotion
import com.pafoid.skate.engine.utils.EulerMath
import com.pafoid.skate.engine.utils.toDegreesF
import org.joml.Quaternionf
import org.joml.Quaternionfc
import org.joml.Vector2f
import org.joml.Vector3f
import kotlin.math.asin
import kotlin.math.atan2

/** One frame of replay camera input, in device units; [ReplayCameraRig] turns it into degrees and metres. */
class ReplayCameraInput {
    /** Mouse pixels this frame (x right, y down). */
    val mouseLook = Vector2f()

    /** Right stick, -1 to 1 (x right, y down). */
    val stickLook = Vector2f()

    /** Free camera move, -1 to 1: x right, y up, z forward. */
    val move = Vector3f()

    var fast = false

    /** Orbit zoom steps this frame: positive moves in. */
    var zoom = 0f

    /** The camera mode switch was pressed this frame. */
    var cycle = false

    /** Enter or leave the replay was pressed this frame. */
    var toggle = false

    fun clear() {
        mouseLook.zero()
        stickLook.zero()
        move.zero()
        fast = false
        zoom = 0f
        cycle = false
        toggle = false
    }
}

/** Where a replay camera is: world position and yaw/pitch in degrees (the [FollowCameraRig] convention). */
class ReplayCameraState {
    var initialized = false
    var yaw = 0f
    var pitch = 0f
    var distance = 0f
    val pivot = Vector3f()
    val position = Vector3f()

    /** The world rotation for [yaw] and [pitch], with no roll. */
    fun rotation(out: Quaternionf): Quaternionf = EulerMath.quatFromEulerDegrees(Vector3f(pitch, yaw, 0f), out)

    fun forward(): Vector3f = freeFlyForward(Vector3f(pitch, yaw, 0f))
}

/** The scene's replay camera tuning and the player's follow camera settings, which apply where they fit. */
class ReplayCameraTuning(val replay: ReplayComponent, val player: CameraSettings) {
    /** Follow and Orbit aim this high above the target's feet. */
    val pivotHeight: Float get() = replay.followHeight + player.heightOffset

    /** The player's distance setting, never negative. */
    val distanceScale: Float get() = player.distanceScale.coerceAtLeast(0f)
}

/**
 * The math of the Follow, Orbit and Free replay cameras, with no scene: each call moves a [ReplayCameraState]. The
 * player's follow camera settings ([CameraSettings]) apply where they fit: distance and height to Follow and Orbit,
 * inverted look to Orbit and Free.
 */
object ReplayCameraRig {
    private const val MAX_FREE_PITCH = 89f

    /**
     * Puts [state] at [position] looking along [rotation], so a new mode starts from the current view. The state stays
     * uninitialized: the next Follow or Orbit call still places its pivot and distance.
     */
    fun startFrom(state: ReplayCameraState, position: Vector3f, rotation: Quaternionfc) {
        val forward = Quaternionf(rotation).conjugate().transform(Vector3f(0f, 0f, -1f))
        state.pitch = asin(-forward.y.coerceIn(-1f, 1f)).toDegreesF()
        state.yaw = atan2(forward.x, -forward.z).toDegreesF()
        state.position.set(position)
        state.initialized = false
    }

    /** Degrees to turn this frame (x right, y down), inverted per axis by the player's settings. */
    fun lookDegrees(input: ReplayCameraInput, tuning: ReplayCameraTuning, dt: Float, out: Vector2f): Vector2f {
        val replay = tuning.replay
        val stick = replay.stickLookSpeed * CameraMotion.clampDt(dt)
        out.set(input.mouseLook).mul(replay.lookSensitivity)
        out.add(input.stickLook.x * stick, input.stickLook.y * stick)
        if (tuning.player.invertX) out.x = -out.x
        if (tuning.player.invertY) out.y = -out.y
        return out
    }

    /**
     * Behind [targetPosition] (feet) facing [targetYaw] (radians, 0 = +Z): the pivot and the heading ease toward the
     * target at [ReplayComponent.followSharpness], so cuts and bumps in the recording are smoothed.
     */
    fun follow(
        state: ReplayCameraState,
        tuning: ReplayCameraTuning,
        targetPosition: Vector3f,
        targetYaw: Float,
        dt: Float,
    ) {
        val replay = tuning.replay
        val wantedPivot = Vector3f(targetPosition).add(0f, tuning.pivotHeight, 0f)
        val wantedYaw = FollowCameraRig.yawBehind(targetYaw)
        state.distance = replay.followDistance * tuning.distanceScale
        state.pitch = replay.followPitch
        if (!state.initialized) {
            state.pivot.set(wantedPivot)
            state.yaw = wantedYaw
            state.initialized = true
        } else {
            val k = smoothing(replay.followSharpness, dt)
            state.pivot.lerp(wantedPivot, k)
            state.yaw += deltaDegrees(state.yaw, wantedYaw) * k
        }
        state.position.set(state.pivot).sub(state.forward().mul(state.distance))
    }

    /** Around [targetPosition]: the look input turns, [ReplayCameraInput.zoom] moves in and out, within the limits. */
    fun orbit(
        state: ReplayCameraState,
        tuning: ReplayCameraTuning,
        targetPosition: Vector3f,
        input: ReplayCameraInput,
        dt: Float,
    ) {
        val replay = tuning.replay
        state.pivot.set(targetPosition).add(0f, tuning.pivotHeight, 0f)
        val minDistance = replay.orbitMinDistance.coerceAtLeast(0f)
        val maxDistance = replay.orbitMaxDistance.coerceAtLeast(minDistance)
        if (!state.initialized) {
            state.distance = replay.orbitDistance * tuning.distanceScale
            state.initialized = true
        }
        val look = lookDegrees(input, tuning, dt, Vector2f())
        state.yaw += look.x
        val maxPitch = maxOf(replay.orbitMinPitch, replay.orbitMaxPitch)
        state.pitch = (state.pitch + look.y).coerceIn(replay.orbitMinPitch, maxPitch)
        state.distance = (state.distance - input.zoom * replay.orbitZoomStep).coerceIn(minDistance, maxDistance)
        state.position.set(state.pivot).sub(state.forward().mul(state.distance))
    }

    /** Flies with [ReplayCameraInput.move] at [ReplayComponent.freeSpeed] along the view, turns with the look input. */
    fun free(state: ReplayCameraState, tuning: ReplayCameraTuning, input: ReplayCameraInput, dt: Float) {
        val replay = tuning.replay
        val look = lookDegrees(input, tuning, dt, Vector2f())
        state.yaw += look.x
        state.pitch = (state.pitch + look.y).coerceIn(-MAX_FREE_PITCH, MAX_FREE_PITCH)
        val rotation = Vector3f(state.pitch, state.yaw, 0f)
        val fast = if (input.fast) replay.freeFastMultiplier else 1f
        val speed = replay.freeSpeed * fast * CameraMotion.clampDt(dt)
        state.position
            .add(freeFlyRight(rotation).mul(input.move.x * speed))
            .add(0f, input.move.y * speed, 0f)
            .add(freeFlyForward(rotation).mul(input.move.z * speed))
        state.initialized = true
    }

    /** 0 or less: no easing. */
    private fun smoothing(sharpness: Float, dt: Float): Float =
        if (sharpness <= 0f) 1f else CameraMotion.smoothing(sharpness, dt)
}
