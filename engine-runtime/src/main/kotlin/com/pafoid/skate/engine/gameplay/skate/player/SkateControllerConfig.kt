package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.gameplay.LocomotionConfig
import com.pafoid.skate.engine.gameplay.camera.SpotCameraTuning
import com.pafoid.skate.engine.gameplay.skate.customize.LookPreviewTuning
import com.pafoid.skate.engine.gameplay.skate.input.ControlTuning
import com.pafoid.skate.engine.gameplay.skate.input.TrickInputSettings
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import kotlinx.serialization.Serializable
import org.joml.Vector3f

enum class SkateState { IDLE, PUSH, RIDE, AIR, GRIND, MANUAL, BAIL, THROW_DOWN }

/**
 * The state requests of configs/skater.controller.json. A [TrickType] name is the clip of a trick that has its own and
 * turns the board itself, with `LATE_` in front when it is asked in the air; `TRICK` is the look of every other one,
 * over the board that the game turns. A `GRAB_` name is that of a [GrabType].
 */
val DEFAULT_SKATE_ANIMATIONS: Map<String, String> = mapOf(
    "IDLE" to "ride_idle",
    "PUSH" to "push",
    "PUSH_MONGO" to "push_mongo",
    "BRAKE" to "brake",
    "RIDE" to "ride",
    "AIR" to "skate_air",
    "OLLIE" to "ollie_pop",
    "KICKFLIP" to "kickflip",
    "HEELFLIP" to "heelflip",
    "SHOVE_IT" to "shove_it",
    "FRONTSIDE_SHOVE_IT" to "fs_shove_it",
    "THREE_SIXTY_SHOVE_IT" to "shove_it_360",
    "FRONTSIDE_THREE_SIXTY_SHOVE_IT" to "fs_shove_it_360",
    "LATE_KICKFLIP" to "late_kickflip",
    "LATE_HEELFLIP" to "late_heelflip",
    "LATE_SHOVE_IT" to "late_shove_it",
    "LATE_FRONTSIDE_SHOVE_IT" to "late_fs_shove_it",
    "LATE_THREE_SIXTY_SHOVE_IT" to "late_shove_it_360",
    "LATE_FRONTSIDE_THREE_SIXTY_SHOVE_IT" to "late_fs_shove_it_360",
    "TRICK" to "ollie",
    "GRAB_MELON" to "grab_melon",
    "GRAB_INDY" to "grab_indy",
    "GRAB_DOUBLE" to "grab_double",
    "GRAB_NOSE" to "grab_nose",
    "GRAB_TAIL" to "grab_tail",
    "GRAB_ROCKET" to "grab_rocket",
    "GRAB_LET_GO" to "grab_let_go",
    "GRIND" to "grind",
    "FIVE_O" to "five_o",
    "NOSEGRIND" to "nosegrind",
    "BOARDSLIDE" to "boardslide",
    "BOARDSLIDE_BACK" to "boardslide_back",
    "MANUAL" to "manual",
    "NOSE_MANUAL" to "nose_manual",
    "BAIL" to "bail",
    Bail.RUN to "bail_run",
    Bail.FALL to "bail_fall",
    Bail.FROM_BELLY to "get_up_front",
    Bail.FROM_BACK to "get_up_back",
    "THROW_DOWN" to "throw_down",
    "STEP_OFF" to "step_off",
    "CROUCH" to "skate_crouch",
)

val DEFAULT_SKATE_BLEND_TIMES: Map<String, Float> = mapOf(
    "ride_idle" to 0.2f,
    "push" to 0.2f,
    "push_mongo" to 0.2f,
    "ride" to 0.2f,
    "skate_air" to 0.2f,
    "ollie_pop" to 0.08f,
    "kickflip" to 0.08f,
    "heelflip" to 0.08f,
    "shove_it" to 0.08f,
    "fs_shove_it" to 0.08f,
    "shove_it_360" to 0.08f,
    "fs_shove_it_360" to 0.08f,
    "late_kickflip" to 0.1f,
    "late_heelflip" to 0.1f,
    "late_shove_it" to 0.1f,
    "late_fs_shove_it" to 0.1f,
    "late_shove_it_360" to 0.1f,
    "late_fs_shove_it_360" to 0.1f,
    "ollie" to 0.05f,
    "grab_melon" to 0.16f,
    "grab_indy" to 0.16f,
    "grab_double" to 0.16f,
    "grab_nose" to 0.16f,
    "grab_tail" to 0.16f,
    "grab_rocket" to 0.16f,
    "grab_let_go" to 0.15f,
    "skate_crouch" to 0.1f,
    "throw_down" to 0.1f,
    "grind" to 0.15f,
    "five_o" to 0.15f,
    "nosegrind" to 0.15f,
    "boardslide" to 0.15f,
    "boardslide_back" to 0.15f,
    "manual" to 0.25f,
    "nose_manual" to 0.25f,
    "bail" to 0.1f,
    "bail_run" to 0.12f,
    "bail_fall" to 0.1f,
    "get_up_front" to 0f,
    "get_up_back" to 0f,
)

/**
 * The preset the skater's components start from; at runtime the game reads the components, not this file, except
 * the `controls` section, which `SkateTrickInputComponent` reads when the game starts.
 */
@Serializable
data class SkateControllerConfig(
    /** When false the character walks until mounted. */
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
    val tricks: TrickTuning = TrickTuning(),
    val grab: GrabTuning = GrabTuning(),
    val combo: ComboTuning = ComboTuning(),
    /** Decides which way a body spin is frontside, and the hand that carries the board: left when regular. */
    val preferredStance: PreferredStance = PreferredStance.REGULAR,
    val spotCamera: SpotCameraTuning = SpotCameraTuning(),
    val lookPreview: LookPreviewTuning = LookPreviewTuning(),
    val prediction: PredictionTuning = PredictionTuning(),
    /** In `Assets/Data/`; blank = built-in humanoid. */
    val skeletonConfig: String = "",
    val animations: Map<String, String> = DEFAULT_SKATE_ANIMATIONS,
    /** Seconds; replaces the controller's own transition durations, states not listed keep them. */
    val blendTimes: Map<String, Float> = DEFAULT_SKATE_BLEND_TIMES,
    /** Read by `SkateTrickInputComponent` when the game starts: the project's copy of this file tunes its schemes. */
    val controls: Map<String, TrickInputSettings> = ControlTuning.defaults(),
    val surfaceResponse: SurfaceResponseTuning = SurfaceResponseTuning(),
)

@Serializable
data class MountTuning(
    /** Metres between character and board. */
    val range: Float = 1.5f,
    val targetName: String = "Skateboard",
    /** Relative to the feet while riding; negative puts it under them. */
    val offsetY: Float = -0.05f,
    /** Board thickness, wheels to deck top. */
    val rideHeight: Float = 0.1f,
    /** Metres across (x) and along (z, + = toward the nose) the board. */
    val stanceOffsetX: Float = 0f,
    val stanceOffsetZ: Float = 0f,
    val walkCamera: CameraTuning = CameraTuning(4f, 1.4f),
    val rideCamera: CameraTuning = CameraTuning(6f, 1.0f),
)

@Serializable
data class CameraTuning(val distance: Float, val height: Float)

@Serializable
data class InputTuning(
    var moveDeadZone: Float = 0.15f,
    var pushStickThreshold: Float = 0.6f,
)

@Serializable
data class PushTuning(
    /** m/s that one push gives from standing. The faster he goes, the less it gives. */
    @Range(min = 0.0) var gain: Float = 2.2f,
    /** m/s at which a push gives nothing: the leg cannot go faster. */
    @Range(min = 0.1) var noGainSpeed: Float = 8f,
    /** Share of the gain with the front foot. */
    @Range(min = 0.0, max = 1.0) var mongoGain: Float = 0.85f,
    /**
     * Seconds of one push and when the foot is on the ground in it, for a push clip without `plant` and `toe_off` marks
     * and for network prediction. The marks of the clip that plays go first.
     */
    @Range(min = 0.1) var cycleSeconds: Float = 1.6f,
    @Range(min = 0.0) var plant: Float = 0.5f,
    @Range(min = 0.0) var toeOff: Float = 0.7f,
    /** Uphill, a skater who keeps pushing does not roll back between two pushes on a slope up to this steep. */
    @Range(min = 0.0, max = 50.0) var holdSlopeDeg: Float = 15f,
)

@Serializable
data class RideTuning(
    /** m/s, without push. */
    var idleSpeed: Float = 0.3f,
    /** m/s², of the wheels at any speed. The surface adds its own. */
    @Range(min = 0.0) var rollingResistance: Float = 0.2f,
    /** 1/m, times the speed squared. */
    @Range(min = 0.0) var airDrag: Float = 0.0045f,
    var brakeDecel: Float = 6f,
    /** rad/s at [slowSpeed] and at [fastSpeed], interpolated. */
    var turnRateSlow: Float = 3.0f,
    var turnRateFast: Float = 1.2f,
    var slowSpeed: Float = 1f,
    var fastSpeed: Float = 10f,
)

@Serializable
data class AirTuning(
    /** N·s; with the 180 kg skater about 0.76 m, enough to get onto a 0.5 m ledge at ride height. */
    var ollieImpulse: Float = 700f,
    /** The ground probe lags behind the take-off. */
    var minAirTime: Float = 0.15f,
    var coyoteTime: Float = 0.1f,
    var airTurnRate: Float = 1.5f,
    /** Degrees between facing and travel direction. */
    var landingToleranceDeg: Float = 60f,
    /** m/s; about a 3.7 m drop. */
    var bailImpactSpeed: Float = 8.5f,
)

@Serializable
data class GrindTuning(
    var minEntrySpeed: Float = 2f,
    var minHoldSpeed: Float = 1f,
    var maxDurationSec: Float = 4f,
    /** Newton seconds, away from the rail, when the brake drops off a grind. */
    var dropOffImpulse: Float = 270f,
)

@Serializable
data class ManualTuning(
    var minSpeed: Float = 2f,
    /** Degrees/s per unit of stick. */
    var balanceGain: Float = 60f,
    /** 1/s. */
    var instability: Float = 1.2f,
    var bailAngleDeg: Float = 35f,
)

/** Stepped without Bullet on flat ground at [groundY]; [mass] turns the ollie impulse into a take-off speed. */
@Serializable
data class PredictionTuning(
    var mass: Float = 180f,
    var gravity: Float = 9.81f,
    var groundY: Float = 0f,
)

/** Scales the surface's own values (`SurfaceType` rolling resistance, grip, pushable, sink depth). */
@Serializable
data class SurfaceResponseTuning(
    /** Off: every surface rides like concrete. */
    var enabled: Boolean = true,
    /** Rolling resistance is the fraction of speed lost per second. */
    var rollingResistanceScale: Float = 1f,
    /** At or above it the board goes exactly where it points; below, carving slides. */
    var fullGrip: Float = 0.8f,
    /** 1/s at [fullGrip], scaled by the grip. */
    var slideRecovery: Float = 20f,
    /** m/s, about walking: no bail, it walks on. */
    var stepOffSpeed: Float = 1.2f,
    /** Sand is 0.35. */
    var stepOffResistance: Float = 0.3f,
    /** Soft landings on sand and snow. */
    var impactAbsorbPerMetre: Float = 5f,
    /** 0..1. */
    var maxImpactAbsorb: Float = 0.5f,
    /** Deep snow 0.12 m: x0.64. */
    var walkSlowPerMetre: Float = 3f,
    /** Share of the normal speed. */
    var minWalkScale: Float = 0.4f,
    /** The collider does not sink. */
    var sinkScale: Float = 1f,
    var particles: Boolean = true,
    /** m/s. */
    var landingParticleImpact: Float = 2f,
    /** 1: the surface preset's own amount. */
    var particleScalePerImpact: Float = 0.25f,
    /** Multiple of the preset's amount. */
    var maxParticleScale: Float = 2f,
    /** m/s², speed times turn rate. */
    var turnParticleAccel: Float = 8f,
    var turnParticleInterval: Float = 0.25f,
    /** Multiple of the preset's amount. */
    var turnParticleScale: Float = 0.4f,
    /** Multiple of the preset's amount. */
    var bailParticleScale: Float = 1.5f,
)

@Serializable
data class BailTuning(
    var recoverySec: Float = 1.2f,
    var drag: Float = 4f,
    /** m/s from which he falls instead of running it out when he misses a trick or loses his balance. */
    @Range(min = 0.0) var fallSpeed: Float = 5f,
    /** m/s from which he falls when he lands sideways or with a hand on the board. */
    @Range(min = 0.0) var sidewaysFallSpeed: Float = 3.5f,
    /** m/s down from which he falls whenever a landing goes wrong. */
    @Range(min = 0.0) var fallImpact: Float = 6f,
    /** Metres within which the board he lost stops on the flat. */
    @Range(min = 0.1) var boardRollsAtMost: Float = 6f,
)

/** The components own the tuning; the character config is only the preset they start from. */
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
