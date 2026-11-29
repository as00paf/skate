package com.pafoid.skate.game.player

import com.pafoid.skate.engine.gameplay.LocomotionConfig
import com.pafoid.skate.game.skateboard.PreferredStance
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import kotlinx.serialization.Serializable
import org.joml.Vector3f

enum class SkateState { IDLE, PUSH, RIDE, AIR, GRIND, MANUAL, BAIL }

/** All skate tuning. Lives in a standalone `*.character.json` file referenced by the PlayerController. */
@Serializable
data class SkateControllerConfig(
    /** Start on the board. When false the character walks (on-foot [onFoot] config) until mounted. */
    val startMounted: Boolean = false,
    val onFoot: LocomotionConfig = LocomotionConfig(),
    val mount: MountTuning = MountTuning(),
    val input: InputTuning = InputTuning(),
    val push: PushTuning = PushTuning(),
    val ride: RideTuning = RideTuning(),
    val air: AirTuning = AirTuning(),
    val grind: GrindTuning = GrindTuning(),
    val manual: ManualTuning = ManualTuning(),
    val bail: BailTuning = BailTuning(),
    /** Air time of each trick of the core set (GPL-21), body spins and named grinds (GPL-23). */
    val tricks: TrickTuning = TrickTuning(),
    /** Combo chaining (GPL-23). */
    val combo: ComboTuning = ComboTuning(),
    /** Foot forward; decides which way a body spin is frontside. */
    val preferredStance: PreferredStance = PreferredStance.REGULAR,
    /** The spot cameras that follow this skater (GPL-23). */
    val spotCamera: SpotCameraTuning = SpotCameraTuning(),
    /** Kinematic network step (GPL-17, [com.pafoid.skate.game.net.SkaterPredictionStep]). */
    val prediction: PredictionTuning = PredictionTuning(),
    /** `*.skeleton.json` (in `Assets/Data/`) with the skater's sockets and equip slots; blank = built-in humanoid. */
    val skeletonConfig: String = "",
    /** Animation clip per [SkateState] name. */
    val animations: Map<String, String> = mapOf(
        // State requests for configs/skater.controller.json (ANI-09); its procedural poses stand in until real clips ship.
        "IDLE" to "ride_idle",
        "PUSH" to "push",
        "RIDE" to "ride",
        "AIR" to "ollie",
        "GRIND" to "grind",
        "MANUAL" to "manual",
        "BAIL" to "bail",
    ),
    /**
     * Fade time in seconds into each controller state (request names above, plus the controller-only `land`). It
     * replaces the controller's own transition durations; states not listed keep them.
     */
    val blendTimes: Map<String, Float> = mapOf(
        "ride_idle" to 0.2f,
        "push" to 0.2f,
        "ride" to 0.2f,
        "ollie" to 0.05f,
        "land" to 0.05f,
        "grind" to 0.15f,
        "manual" to 0.2f,
        "bail" to 0.1f,
    ),
)

@Serializable
data class MountTuning(
    /** Max distance in meters between character and board to mount. */
    val range: Float = 1.5f,
    /** Scene object name of the board. */
    val targetName: String = "Skateboard",
    /** Board centre height relative to the character origin (feet) while riding; negative puts it under the feet. */
    val offsetY: Float = -0.05f,
    /** Height of the feet above the ground while riding (board thickness, wheels to deck top). */
    val rideHeight: Float = 0.1f,
    /** Stance: board centre relative to the feet across (x) and along (z, + = toward the nose) the board, meters. */
    val stanceOffsetX: Float = 0f,
    val stanceOffsetZ: Float = 0f,
    /** Camera framing while walking. */
    val walkCamera: CameraTuning = CameraTuning(4f, 1.4f),
    /** Camera framing while skating (further back, lower). */
    val rideCamera: CameraTuning = CameraTuning(6f, 1.0f),
)

@Serializable
data class CameraTuning(val distance: Float, val height: Float)

/** Spot camera that follows the skater from the nearest zone spot (GPL-23, [com.pafoid.skate.game.camera.SpotCameraSystem]). */
@Serializable
data class SpotCameraTuning(
    /** Scene object name of the camera driven from the spots. */
    val cameraName: String = "SpotCamera",
    /** [com.pafoid.skate.engine.ecs.GameObject.tag] of the spot markers (one per park zone). */
    val spotTag: String = "CameraSpot",
    /** Horizontal distance kept to the skater, in metres. */
    val minDistance: Float = 3f,
    val maxDistance: Float = 9f,
    /** How fast the camera catches up, in 1/s. */
    val followSharpness: Float = 3f,
    /** Height above the skater's feet it aims at, in metres. */
    val aimHeight: Float = 1f,
)

@Serializable
data class InputTuning(
    val moveDeadZone: Float = 0.15f,
    /** Stick forward past this value also counts as a push. */
    val pushStickThreshold: Float = 0.6f,
)

@Serializable
data class PushTuning(
    val acceleration: Float = 4f,
    val maxSpeed: Float = 6f,
)

@Serializable
data class RideTuning(
    /** Below this speed (m/s) and without push the skater is idle. */
    val idleSpeed: Float = 0.3f,
    val rollingDrag: Float = 0.6f,
    val brakeDecel: Float = 6f,
    /** Turn rate in rad/s at [slowSpeed] and at [fastSpeed] (linearly interpolated). */
    val turnRateSlow: Float = 3.0f,
    val turnRateFast: Float = 1.2f,
    val slowSpeed: Float = 1f,
    val fastSpeed: Float = 10f,
)

@Serializable
data class AirTuning(
    /** Upward impulse (N·s) of an ollie; with the 180 kg skater about 0.76 m, enough to get onto a 0.5 m ledge at ride height. */
    val ollieImpulse: Float = 700f,
    /** Seconds after leaving the ground before landing can be detected. */
    val minAirTime: Float = 0.15f,
    val coyoteTime: Float = 0.1f,
    val airTurnRate: Float = 1.5f,
    /** Landing heading error in degrees (facing vs travel direction) above which the skater bails. */
    val landingToleranceDeg: Float = 60f,
    /** Touchdown fall speed in m/s at or above which the skater bails (about a 3.7 m drop at 8.5 m/s). */
    val bailImpactSpeed: Float = 8.5f,
)

@Serializable
data class GrindTuning(
    val minEntrySpeed: Float = 2f,
    val minHoldSpeed: Float = 1f,
    val maxDurationSec: Float = 4f,
)

@Serializable
data class ManualTuning(
    val minSpeed: Float = 2f,
    /** Gain of the stick correction in degrees/s per unit of stick. */
    val balanceGain: Float = 60f,
    /** Rate at which the balance angle grows away from zero (1/s). */
    val instability: Float = 1.2f,
    val bailAngleDeg: Float = 35f,
)

/**
 * The networked skater is stepped without Bullet: it rides on a flat ground at [groundY] and turns the ollie impulse
 * into a take-off speed with [mass] (the Skater prefab's body mass).
 */
@Serializable
data class PredictionTuning(
    val mass: Float = 180f,
    val gravity: Float = 9.81f,
    val groundY: Float = 0f,
)

@Serializable
data class BailTuning(
    val recoverySec: Float = 1.2f,
    val drag: Float = 4f,
)

/**
 * The skater's `MountRiderComponent`, filled from this config's [MountTuning] (GPL-40d): the components own the
 * tuning, the character config is only the preset they start from. The camera framing is on (walk and ride).
 */
fun SkateControllerConfig.mountRider(): MountRiderComponent = MountRiderComponent(
    mountTargetName = mount.targetName,
    range = mount.range,
    mountOffset = Vector3f(mount.stanceOffsetX, mount.offsetY, mount.stanceOffsetZ),
    rideHeight = mount.rideHeight,
    startMounted = startMounted,
    cameraPresets = true,
    walkCameraDistance = mount.walkCamera.distance,
    walkCameraHeight = mount.walkCamera.height,
    rideCameraDistance = mount.rideCamera.distance,
    rideCameraHeight = mount.rideCamera.height,
)
