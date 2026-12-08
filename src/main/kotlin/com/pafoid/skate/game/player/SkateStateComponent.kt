package com.pafoid.skate.game.player

import com.pafoid.skate.engine.animation.graph.ParameterDef
import com.pafoid.skate.engine.animation.graph.ParameterType
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.gameplay.FlickPlayback
import com.pafoid.skate.engine.gameplay.MountRequest
import com.pafoid.skate.engine.gameplay.ProvidesSkeletonConfig
import com.pafoid.skate.engine.gameplay.WritesAnimationParameters
import com.pafoid.skate.engine.gameplay.camera.SpotCameraTuning
import com.pafoid.skate.engine.terrain.surface.SurfaceTracker
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.game.input.SkateIntent
import com.pafoid.skate.game.skateboard.PreferredStance
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector2f

/**
 * The skater's riding tuning and state (GPL-40e, replaces `SkateBehavior` and its `SkateContext`). The tuning
 * sections are the riding part of [SkateControllerConfig] (on-foot tuning is the `LocomotionComponent`'s, mount
 * tuning the `MountRiderComponent`'s, combo tuning the [SkateComboComponent]'s), edited in the inspector; a
 * `*.character.json` is only the preset they start from ([of]). The runtime fields are written by `SkateIntentSystem`
 * (the intent) and `SkateStateSystem` (everything else) through [SkateStep]; nothing of it is saved.
 */
@Serializable
class SkateStateComponent(
    var input: InputTuning = InputTuning(),
    var push: PushTuning = PushTuning(),
    var ride: RideTuning = RideTuning(),
    var air: AirTuning = AirTuning(),
    var grind: GrindTuning = GrindTuning(),
    var manual: ManualTuning = ManualTuning(),
    var bail: BailTuning = BailTuning(),
    /** Air time of each trick of the core set (GPL-21), body spins and named grinds (GPL-23). */
    var tricks: TrickTuning = TrickTuning(),
    /** Foot forward; decides which way a body spin is frontside. */
    var preferredStance: PreferredStance = PreferredStance.REGULAR,
    /** The spot cameras that follow this skater (GPL-23). */
    var spotCamera: SpotCameraTuning = SpotCameraTuning(),
    /** Kinematic network step (GPL-17, [com.pafoid.skate.game.net.SkaterPredictionStep]). */
    var prediction: PredictionTuning = PredictionTuning(),
    /** How sand, snow, ice... change riding and walking (GPL-49). */
    var surfaceResponse: SurfaceResponseTuning = SurfaceResponseTuning(),
    /** `*.skeleton.json` (in `Assets/Data/`) with the skater's sockets and equip slots; blank = built-in humanoid. */
    override var skeletonConfig: String = "",
    /** Animation clip (controller state request) per [SkateState] name. */
    var animations: Map<String, String> = DEFAULT_SKATE_ANIMATIONS,
) : Component(), WritesAnimationParameters, ProvidesSkeletonConfig {

    /** Riding state (meaningful while the `MountRiderComponent` is mounted) and the seconds spent in it. */
    @Transient var state: SkateState = SkateState.IDLE
    @Transient var stateTime: Float = 0f
    @Transient var previousState: SkateState? = null

    /** What the rider asks for this frame (written by `SkateIntentSystem`). */
    @Transient var intent: SkateIntent = SkateIntent.NONE
    /** Mount change asked for this frame, applied by `SkateStateSystem`. */
    @Transient var mountRequest: MountRequest = MountRequest.NONE

    @Transient var speed: Float = 0f
    /** Vertical speed in m/s, + up. */
    @Transient var verticalSpeed: Float = 0f
    @Transient var grounded: Boolean = true
    @Transient var airborneTime: Float = 0f
    /** Fastest downward speed (m/s) since leaving the ground; the impact when touching down. */
    @Transient var fallSpeed: Float = 0f
    /** Fall speed of the last landing, kept for the animation after the air state ends. */
    @Transient var landingImpact: Float = 0f
    @Transient var pushHeld: Boolean = false
    @Transient var manualHeld: Boolean = false
    @Transient var jumpPressed: Boolean = false
    @Transient var nearGrindable: Boolean = false
    /** Facing vs travel direction in degrees (0..180), 0 when unknown. */
    @Transient var landingErrorDeg: Float = 0f
    /** Rolling backward (landed a 180, GPL-23): the board travels opposite to the rider's facing. */
    @Transient var fakie: Boolean = false
    /** Air turn since the pop in radians (+ = left); names the body spin on landing. */
    @Transient var spinTurn: Float = 0f
    /** The pop started a body spin: the air turn rate is [TrickTuning.spinTurnRate]. */
    @Transient var spinning: Boolean = false
    /** A board trick at the pop can spin too: only with the flick-it scheme (the stick picks the flip otherwise). */
    @Transient var spinWithTrick: Boolean = true
    @Transient var grindType: GrindType = GrindType.FIFTY_FIFTY
    @Transient var manualType: ManualType = ManualType.MANUAL
    /** Signed manual balance in degrees; 0 = perfectly balanced. */
    @Transient var manualAngle: Float = 0f
    /** The pop of this frame (the AIR state was entered with an ollie). */
    @Transient var ollie: Boolean = false
    /** Steering / lean stick this frame (see [SkateIntent.move]). */
    @Transient val move: Vector2f = Vector2f()
    /** Trick the control scheme asks for this frame. */
    @Transient var requestedTrick: TrickType? = null
    /** Trick in the air (null: none, e.g. rolled off a ledge) and how long it has been going. */
    @Transient var trick: TrickType? = null
    @Transient var trickTime: Float = 0f
    /** The board's pop flick (GPL-46, [TrickTuning.popFlick]), started at the pop. */
    @Transient val popFlick: FlickPlayback = FlickPlayback()
    /** Surface under the skater (the board while riding), written by `SkateSurfaceSystem`; null: unknown (rides as concrete). */
    @Transient var groundSurface: SurfaceType? = null
    /** Border hysteresis of [groundSurface] (REN-44 §3.2). */
    @Transient val surfaceTracker: SurfaceTracker = SurfaceTracker()

    /** The surface the response rules use: [groundSurface], or null when unknown or [SurfaceResponseTuning.enabled] is off. */
    val responseSurface: SurfaceType? get() = groundSurface?.takeIf { surfaceResponse.enabled }

    /** Landing error counting a backward (fakie) landing as straight: 0..90 degrees. */
    val straightErrorDeg: Float get() = minOf(landingErrorDeg, 180f - landingErrorDeg)

    /** Board across its travel, as for a boardslide. */
    val acrossTravel: Boolean
        get() = landingErrorDeg >= tricks.boardslideMinDeg && landingErrorDeg <= 180f - tricks.boardslideMinDeg

    /** The board can lock onto the grindable edge under it now (falling or rolling onto it fast enough). */
    val canLockGrind: Boolean get() = nearGrindable && speed >= grind.minEntrySpeed && verticalSpeed <= 0f

    /** The fall speed left once the surface under the board absorbed part of it (GPL-49: soft landings on sand and snow). */
    val softenedImpact: Float get() = SkateSurfaceResponse.landingImpact(fallSpeed, responseSurface, surfaceResponse)

    /** The board has not finished [trick] yet: touching down now is a bail. */
    val trickUnfinished: Boolean get() = trick?.let { trickTime < tricks.duration(it) } ?: false

    override val animationParameters: List<ParameterDef> get() = ANIMATION_PARAMETERS

    /**
     * This component's tuning as a full character config (on-foot, mount and combo sections and the blend times,
     * which are the `CharacterAnimationComponent`'s since GPL-40f, from [base]).
     */
    fun toConfig(base: SkateControllerConfig = SkateControllerConfig()): SkateControllerConfig = base.copy(
        input = input.copy(), push = push.copy(), ride = ride.copy(), air = air.copy(), grind = grind.copy(),
        manual = manual.copy(), bail = bail.copy(), tricks = tricks.deepCopy(), preferredStance = preferredStance,
        spotCamera = spotCamera.copy(), prediction = prediction.copy(), skeletonConfig = skeletonConfig,
        animations = animations, surfaceResponse = surfaceResponse.copy(),
    )

    override fun reset() {
        state = SkateState.IDLE
        stateTime = 0f
        previousState = null
        intent = SkateIntent.NONE
        mountRequest = MountRequest.NONE
        speed = 0f
        verticalSpeed = 0f
        grounded = true
        airborneTime = 0f
        fallSpeed = 0f
        landingImpact = 0f
        pushHeld = false
        manualHeld = false
        jumpPressed = false
        nearGrindable = false
        landingErrorDeg = 0f
        fakie = false
        spinTurn = 0f
        spinning = false
        spinWithTrick = true
        grindType = GrindType.FIFTY_FIFTY
        manualType = ManualType.MANUAL
        manualAngle = 0f
        ollie = false
        move.zero()
        requestedTrick = null
        trick = null
        trickTime = 0f
        popFlick.stop()
        groundSurface = null
        surfaceTracker.reset()
    }

    companion object {
        const val P_SPEED = "speed"
        const val P_VERTICAL_SPEED = "verticalSpeed"
        const val P_AIR_TIME = "airTime"
        const val P_LAND_IMPACT = "landImpact"
        const val P_MANUAL_BALANCE = "manualBalance"
        const val P_TURN = "turn"

        /**
         * Controller parameters (floats) written every frame (GPL-31): `speed` (m/s), `verticalSpeed` (m/s, + up),
         * `airTime` (s), `landImpact` (fall speed of the last landing, m/s), `manualBalance` (-1..1 toward a bail)
         * and `turn` (steering stick, -1..1).
         */
        val ANIMATION_PARAMETERS: List<ParameterDef> =
            listOf(P_SPEED, P_VERTICAL_SPEED, P_AIR_TIME, P_LAND_IMPACT, P_MANUAL_BALANCE, P_TURN)
                .map { ParameterDef(it, ParameterType.FLOAT) }

        /** A component filled from [config]'s riding sections (copies: editing the component leaves [config] alone). */
        fun of(config: SkateControllerConfig = SkateControllerConfig()) = SkateStateComponent(
            input = config.input.copy(), push = config.push.copy(), ride = config.ride.copy(), air = config.air.copy(),
            grind = config.grind.copy(), manual = config.manual.copy(), bail = config.bail.copy(),
            tricks = config.tricks.deepCopy(), preferredStance = config.preferredStance,
            spotCamera = config.spotCamera.copy(), prediction = config.prediction.copy(),
            skeletonConfig = config.skeletonConfig, animations = config.animations,
            surfaceResponse = config.surfaceResponse.copy(),
        )
    }
}
