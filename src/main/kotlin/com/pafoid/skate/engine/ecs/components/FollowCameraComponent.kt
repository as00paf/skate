package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.camera.CameraShake
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f

/**
 * Third-person follow camera (GPL-05), put on a camera object; `FollowCameraSystem` drives it while the scene
 * runs. All settings are plain fields, so they can be tuned in the Properties panel and saved with the scene.
 *
 * - **Follow:** the camera looks at a pivot [pivotHeight] above the object named [targetName], trailing it at
 *   [followSharpness]. When the target is a player whose behaviour gives a camera preset (walking vs riding),
 *   [usePlayerPresets] blends to that preset's distance and height.
 * - **Orbit:** the target's look input (right stick / captured mouse) turns the camera around the pivot, pitch kept
 *   within [minPitch]..[maxPitch] (degrees, + looks down). After [autoAlignDelay] s without look input, while the
 *   target moves away from the camera (within [autoAlignMaxAngle]), the camera swings back behind it.
 * - **Spring arm:** a sphere of [probeRadius] is swept from the pivot to the camera. The arm shortens at once to stay
 *   in front of whatever it hits (never below [minDistance]), then eases back out at [returnSharpness].
 * - **Shake:** [shake] adds trauma. Impacts on the target at or above [impactShakeImpulse] add [impactShake].
 * - **Water** (GPL-70, GPL-29 §5): the camera stays out of a band of [waterBand] around the water's surface, on the
 *   side the target's head is on, so it never shows a half-underwater frame. While the target swims the pivot is
 *   [swimPivotHeight] above it, and while it swims under water the pitch range widens to
 *   [underwaterMinPitch]..[underwaterMaxPitch] (both blend at [presetSharpness]).
 */
@Serializable
class FollowCameraComponent(
    @GameObjectRef var targetName: String = "Skater",
    @Range(min = 0.0) var distance: Float = 4f,
    var pivotHeight: Float = 1.4f,
    @Range(min = -89.0, max = 89.0) var pitch: Float = 12f,
    @Range(min = -89.0, max = 89.0) var minPitch: Float = -20f,
    @Range(min = -89.0, max = 89.0) var maxPitch: Float = 70f,
    var usePlayerPresets: Boolean = true,
    @Range(min = 0.0) var presetSharpness: Float = 3f,
    @Range(min = 0.0) var followSharpness: Float = 12f,
    /** Degrees of orbit per unit of look input. */
    @Range(min = 0.0) var orbitSensitivity: Float = 1f,
    var autoAlign: Boolean = true,
    @Range(min = 0.0) var autoAlignDelay: Float = 1.5f,
    @Range(min = 0.0) var autoAlignSharpness: Float = 2.5f,
    /** Target speed (m/s) below which the camera does not swing behind it. */
    @Range(min = 0.0) var autoAlignMinSpeed: Float = 0.5f,
    /**
     * The camera swings behind the target only while the target faces within this many degrees of the camera's view:
     * running sideways or toward the camera leaves it where it is.
     */
    @Range(min = 0.0, max = 180.0) var autoAlignMaxAngle: Float = 40f,
    var collision: Boolean = true,
    @Range(min = 0.0, max = 2.0) var probeRadius: Float = 0.25f,
    @Range(min = 0.0) var minDistance: Float = 0.6f,
    @Range(min = 0.0) var returnSharpness: Float = 4f,
    /** Trauma lost per second. */
    @Range(min = 0.0) var shakeDecay: Float = 1.2f,
    @Range(min = 0.0, max = 2.0) var shakeMaxOffset: Float = 0.12f,
    @Range(min = 0.0, max = 45.0) var shakeMaxRoll: Float = 2.5f,
    @Range(min = 0.0, max = 100.0) var shakeFrequency: Float = 15f,
    @Range(min = 0.0) var impactShakeImpulse: Float = 150f,
    @Range(min = 0.0, max = 1.0) var impactShake: Float = 0.5f,
    /** Half height of the band around the water's surface the camera keeps out of (m); 0 = off. */
    @Range(min = 0.0, max = 2.0) var waterBand: Float = 0.2f,
    /** Pivot height above the target while it swims (m): a swimmer's head is lower than a walker's. */
    @Range(min = 0.0, max = 3.0) var swimPivotHeight: Float = 0.6f,
    /** Lowest orbit pitch while the target swims under water (degrees). */
    @Range(min = -89.0, max = 89.0) var underwaterMinPitch: Float = -70f,
    /** Highest orbit pitch while the target swims under water (degrees). */
    @Range(min = -89.0, max = 89.0) var underwaterMaxPitch: Float = 70f,
) : Component() {

    /** Runtime state, rebuilt on each Play (not saved, not shown in the inspector). */
    @Transient val state = FollowCameraState()

    /** Lowest and highest orbit pitch; a Min Pitch set above Max Pitch is read as both at Min Pitch (never a crash). */
    val pitchMin: Float get() = minPitch
    val pitchMax: Float get() = maxOf(minPitch, maxPitch)

    /** [value] kept within [pitchMin]..[pitchMax]. */
    fun clampPitch(value: Float): Float = value.coerceIn(pitchMin, pitchMax)

    /** Adds [amount] (0..1) of shake trauma. */
    fun shake(amount: Float) {
        state.trauma = CameraShake.add(state.trauma, amount)
    }
}

/** Per-play state of a [FollowCameraComponent]; [initialized] false makes the next update snap instead of easing. */
class FollowCameraState {
    var initialized = false
    /** [ComponentSettings] seen last frame: an edit snaps the camera to the new pose (ECS-21). */
    var settings: List<Any?>? = null
    /** Orbit angles in degrees, camera convention (see [Transform.lookAt]). */
    var yaw = 0f
    var pitch = 0f
    /** Distance and pivot height eased toward the current preset. */
    var distance = 0f
    var pivotHeight = 0f
    val pivot = Vector3f()
    /** Spring-arm length after collision. */
    var armLength = 0f
    var trauma = 0f
    var time = 0f
    /** Seconds since the last look input. */
    var idle = 0f
    /** Orbit pitch limits in force, eased between the normal and the underwater ones (GPL-70). */
    var minPitch = 0f
    var maxPitch = 0f
    /** Vertical push keeping the camera out of the water's surface band, eased (GPL-70). */
    var waterLift = 0f
}
