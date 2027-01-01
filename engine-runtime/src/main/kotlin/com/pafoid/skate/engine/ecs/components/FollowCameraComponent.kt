package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.camera.CameraDuck
import com.pafoid.skate.engine.gameplay.camera.CameraSettings
import com.pafoid.skate.engine.gameplay.camera.CameraShake
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f

/**
 * - **Orbit:** pitch is kept within [minPitch]..[maxPitch] (degrees, + looks down). After [autoAlignDelay] s without
 *   look input, while the target moves, the camera swings back behind it. Round an outer corner of a
 *   ledge it always does.
 * - **Spring arm:** a sphere of [probeRadius] is swept from the pivot to the camera. The arm shortens at once to stay
 *   in front of whatever it hits (never below [minDistance]), then eases back out at [returnSharpness].
 * - **Low ceilings:** where the ceiling is within [duckHeadroom] of the pivot, the camera ducks under it instead of
 *   being squeezed against the target, and rises again once the way to its usual place is clear.
 * - **Water:** the camera stays out of a band of [waterBand] around the water's surface, on the side the target's
 *   head is on, so it never shows a half-underwater frame.
 * - **Speed and corners** (off by default, for vehicles): the view widens with speed ([speedFov]), turns into a corner
 *   ([lookAhead]), and the pivot never trails the target by more than [maxTrail].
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

    /** Under a low ceiling the pivot drops below it and the camera levels out behind the target. */
    var duckUnderCeilings: Boolean = true

    /** A ceiling closer than this above the pivot is low (m). */
    @field:Range(min = 0.0, max = 3.0)
    var duckHeadroom: Float = 0.4f

    @field:Range(min = 0.0)
    var duckSharpness: Float = 12f

    /** How fast the aim goes to the middle of a target that hangs or swings, and back; 0 = at once. */
    @field:Range(min = 0.0)
    var bodyAimSharpness: Float = 6f

    /** Farthest the pivot trails the target (m); 0 = no limit, so the camera falls back as the target speeds up. */
    @field:Range(min = 0.0)
    var maxTrail: Float = 0f

    /** Degrees the camera's field of view widens by at [speedFovAt]; 0 = off. A player's own FOV widens alike. */
    @field:Range(min = 0.0, max = 90.0)
    var speedFov: Float = 0f

    /** Target speed (m/s) at which [speedFov] is reached. */
    @field:Range(min = 0.0)
    var speedFovAt: Float = 55f

    /** The view turns to where the target will be heading in this many seconds; 0 = off. */
    @field:Range(min = 0.0)
    var lookAhead: Float = 0f

    /** Most the view turns off the target for [lookAhead] (degrees), which keeps the target near the middle. */
    @field:Range(min = 0.0, max = 45.0)
    var lookAheadMax: Float = 10f

    @Transient val state = FollowCameraState()

    /** A Min Pitch set above Max Pitch is read as both at Min Pitch (never a crash). */
    val pitchMin: Float get() = minPitch
    val pitchMax: Float get() = maxOf(minPitch, maxPitch)

    fun clampPitch(value: Float): Float = value.coerceIn(pitchMin, pitchMax)

    /** Adds [amount] (0..1) of shake trauma. */
    fun shake(amount: Float) {
        state.trauma = CameraShake.add(state.trauma, amount)
    }
}

/** [initialized] false makes the next update snap instead of easing. */
class FollowCameraState {
    var initialized = false
    /** [ComponentSettings] seen last frame: an edit snaps the camera to the new pose. */
    var settings: List<Any?>? = null
    /** Orbit angles in degrees, camera convention (see [Transform.lookAt]). */
    var yaw = 0f
    var pitch = 0f
    var distance = 0f
    var pivotHeight = 0f
    val pivot = Vector3f()

    /** From [pivotHeight] over the feet to where the camera aims; zero but for a target that hangs or swings. */
    val aim = Vector3f()

    /** Where the pivot settles for a target with its feet at [feet]. */
    fun pivotOver(feet: Vector3f): Vector3f = Vector3f(feet).add(aim.x, pivotHeight + aim.y, aim.z)

    var armLength = 0f
    var trauma = 0f
    var time = 0f
    var idle = 0f
    var minPitch = 0f
    var maxPitch = 0f
    var waterLift = 0f
    val duck = CameraDuck()

    /** 0..1 of the component's speed FOV. */
    var speedShare = 0f

    /** Degrees the view is turned off the orbit's yaw, into the corner. */
    var lookAhead = 0f

    /** The player's settings the last update used: a change jumps to the new distance and height. */
    var cameraSettings: CameraSettings? = null

    /** Degrees the whole view is turned round the target, + to the right; a script sets it. */
    var yawOffset = 0f

    /** Where the camera is round the target: the orbit's [yaw] turned by [yawOffset]. */
    val viewYaw: Float get() = yaw + yawOffset

    /** A script's field of view in place of the authored one; NaN = none. */
    var scriptFov = Float.NaN

    /** The camera object's authored field of view, kept while another one overrides it; NaN = not read. */
    var authoredFov = Float.NaN
}
