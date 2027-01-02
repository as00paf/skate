package com.pafoid.skate.engine.ecs.components
import com.pafoid.skate.engine.animation.ClipMark
import com.pafoid.skate.engine.animation.graph.ParameterDef
import com.pafoid.skate.engine.animation.graph.ParameterType
import com.pafoid.skate.engine.animation.ik.CarrySide
import com.pafoid.skate.engine.gameplay.CarriesByStance
import com.pafoid.skate.engine.gameplay.FlickPlayback
import com.pafoid.skate.engine.gameplay.MountRequest
import com.pafoid.skate.engine.gameplay.ProvidesSkeletonConfig
import com.pafoid.skate.engine.gameplay.WritesAnimationParameters
import com.pafoid.skate.engine.gameplay.camera.SpotCameraTuning
import com.pafoid.skate.engine.gameplay.skate.customize.LookPreviewTuning
import com.pafoid.skate.engine.gameplay.skate.input.SkateIntent
import com.pafoid.skate.engine.gameplay.skate.player.AirTuning
import com.pafoid.skate.engine.gameplay.skate.player.Bail
import com.pafoid.skate.engine.gameplay.skate.player.BailTuning
import com.pafoid.skate.engine.gameplay.skate.player.DEFAULT_SKATE_ANIMATIONS
import com.pafoid.skate.engine.gameplay.skate.player.GrabHold
import com.pafoid.skate.engine.gameplay.skate.player.GrabTuning
import com.pafoid.skate.engine.gameplay.skate.player.GrindTuning
import com.pafoid.skate.engine.gameplay.skate.player.GrindType
import com.pafoid.skate.engine.gameplay.skate.player.InputTuning
import com.pafoid.skate.engine.gameplay.skate.player.ManualTuning
import com.pafoid.skate.engine.gameplay.skate.player.ManualType
import com.pafoid.skate.engine.gameplay.skate.player.PredictionTuning
import com.pafoid.skate.engine.gameplay.skate.player.PushStroke
import com.pafoid.skate.engine.gameplay.skate.player.PushTuning
import com.pafoid.skate.engine.gameplay.skate.player.RideTuning
import com.pafoid.skate.engine.gameplay.skate.player.SkateControllerConfig
import com.pafoid.skate.engine.gameplay.skate.player.SkateFacing
import com.pafoid.skate.engine.gameplay.skate.player.SkateState
import com.pafoid.skate.engine.gameplay.skate.player.SkateSurfaceResponse
import com.pafoid.skate.engine.gameplay.skate.player.StepOff
import com.pafoid.skate.engine.gameplay.skate.player.SurfaceResponseTuning
import com.pafoid.skate.engine.gameplay.skate.player.TrickClip
import com.pafoid.skate.engine.gameplay.skate.player.TrickTuning
import com.pafoid.skate.engine.gameplay.skate.player.TrickType
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import com.pafoid.skate.engine.terrain.surface.SurfaceTracker
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector2f

/**
 * The skater's riding tuning and runtime state; a `*.character.json` is only the preset it starts from ([of]). The
 * runtime fields are written through [SkateStep] and are never saved. One constructor property per saved section.
 */
@Suppress("LongParameterList")
@Serializable
class SkateStateComponent(
    var input: InputTuning = InputTuning(),
    var push: PushTuning = PushTuning(),
    var ride: RideTuning = RideTuning(),
    var air: AirTuning = AirTuning(),
    var grind: GrindTuning = GrindTuning(),
    var manual: ManualTuning = ManualTuning(),
    var bail: BailTuning = BailTuning(),
    var tricks: TrickTuning = TrickTuning(),
    var grab: GrabTuning = GrabTuning(),
    /** Decides which way a body spin is frontside, and the hand that carries the board: left when regular. */
    var preferredStance: PreferredStance = PreferredStance.REGULAR,
    var spotCamera: SpotCameraTuning = SpotCameraTuning(),
    var lookPreview: LookPreviewTuning = LookPreviewTuning(),
    var prediction: PredictionTuning = PredictionTuning(),
    var surfaceResponse: SurfaceResponseTuning = SurfaceResponseTuning(),
    /** In `Assets/Data/`; blank = built-in humanoid. */
    override var skeletonConfig: String = "",
    /** Controller state request per [SkateState] name, or per [TrickType] name for a trick with its own clip. */
    var animations: Map<String, String> = DEFAULT_SKATE_ANIMATIONS,
) : Component(), WritesAnimationParameters, ProvidesSkeletonConfig, CarriesByStance {

    /** Meaningful while the `MountRiderComponent` is mounted. */
    @Transient var state: SkateState = SkateState.IDLE
    @Transient var stateTime: Float = 0f
    @Transient var previousState: SkateState? = null

    @Transient var intent: SkateIntent = SkateIntent.NONE
    @Transient var mountRequest: MountRequest = MountRequest.NONE

    @Transient var speed: Float = 0f
    /** m/s, + up. */
    @Transient var verticalSpeed: Float = 0f
    @Transient var grounded: Boolean = true
    @Transient var airborneTime: Float = 0f
    /** m/s since leaving the ground; the impact when touching down. */
    @Transient var fallSpeed: Float = 0f
    /** Kept for the animation after the air state ends. */
    @Transient var landingImpact: Float = 0f

    /** How far a board thrown from the hand is on its way under the feet: 0 to 1, 1 when there is none. */
    @Transient var throwProgress: Float = 1f

    /** m/s, kept from the run through the throw. */
    @Transient var throwSpeed: Float = 0f

    /** Seconds into the throw-down clip; NaN when it has no marks and plays at its own pace. */
    @Transient var throwClipTime: Float = Float.NaN

    /** m/s on top of [throwSpeed]: who throws it down from standing steps after the board. */
    @Transient var throwStep: Float = 0f

    @Transient val stepOff: StepOff = StepOff()

    @Transient val bailing: Bail = Bail()

    /** How crooked the last landing was: 0 straight, 1 just not a bail. */
    @Transient var landingCrooked: Float = 0f

    /** After a crooked landing, until the board points where he goes. */
    @Transient var skidding: Boolean = false

    @Transient var pushHeld: Boolean = false

    @Transient val stroke: PushStroke = PushStroke()

    @Transient var brakeHeld: Boolean = false
    @Transient var manualHeld: Boolean = false
    /** Asked by the trick stick on entering a manual; null lets the lean pick. */
    @Transient var requestedManual: ManualType? = null
    /** Share of [AirTuning.ollieImpulse] for the next ollie. */
    @Transient var popStrength: Float = 1f
    @Transient var jumpPressed: Boolean = false
    @Transient var nearGrindable: Boolean = false
    /** Degrees between facing and travel direction (0..180), 0 when unknown. */
    @Transient var landingErrorDeg: Float = 0f
    /** The board travels opposite to the rider's facing. */
    @Transient var fakie: Boolean = false
    /** Radians since the pop, + = left; names the body spin on landing. */
    @Transient var spinTurn: Float = 0f
    /** The air turn rate is [TrickTuning.spinTurnRate]. */
    @Transient var spinning: Boolean = false
    /** Off where the steering stick picks the flip (buttons). */
    @Transient var spinWithTrick: Boolean = true
    @Transient var grindType: GrindType = GrindType.FIFTY_FIFTY

    /** The way along the rail, radians; NaN before the first step of a grind. */
    @Transient var grindYaw: Float = Float.NaN

    /** A boardslide that goes the way his back looks. */
    @Transient var slidesBackFirst: Boolean = false

    /** Metres he sits lower for the board to lie on a rail. */
    @Transient var railSink: Float = 0f

    @Transient var manualType: ManualType = ManualType.MANUAL
    /** Degrees; 0 = perfectly balanced. */
    @Transient var manualAngle: Float = 0f
    /** The AIR state was entered with an ollie this frame. */
    @Transient var ollie: Boolean = false
    @Transient val move: Vector2f = Vector2f()

    /** How far he leans into a turn: 1 = fully over his toes, -1 = over his heels. */
    @Transient var carve: Float = 0f

    @Transient val facing: SkateFacing = SkateFacing()

    /** Half way from the steering to [carve], so that a lean starts and ends softly. */
    @Transient var carveLead: Float = 0f

    @Transient var requestedTrick: TrickType? = null

    /** The key in [animations] of the clip that plays the trick; null or not there: the trick has none of its own. */
    @Transient var trickClip: String? = null

    /** Of the clip of [trickClip]; empty when it has none. */
    @Transient var popMarks: List<ClipMark> = emptyList()

    /** Seconds into the crouch clip; NaN when he does not crouch. */
    @Transient var crouchTime: Float = Float.NaN

    /** Seconds into the clip of [trickClip]. */
    @Transient var popClipTime: Float = 0f

    /** Null when none, e.g. rolled off a ledge. */
    @Transient var trick: TrickType? = null
    @Transient var trickTime: Float = 0f

    @Transient val grabbing: GrabHold = GrabHold()

    @Transient val popFlick: FlickPlayback = FlickPlayback()
    /** The board while riding; null: unknown, rides as concrete. */
    @Transient var groundSurface: SurfaceType? = null
    @Transient val surfaceTracker: SurfaceTracker = SurfaceTracker()

    /** Null when unknown or the response is off. */
    val responseSurface: SurfaceType? get() = groundSurface?.takeIf { surfaceResponse.enabled }

    /** Counts a backward (fakie) landing as straight: 0..90 degrees. */
    val straightErrorDeg: Float get() = minOf(landingErrorDeg, 180f - landingErrorDeg)

    /** In the air off the end of a boardslide, without a pop. */
    val leavesSliding: Boolean
        get() = state == SkateState.AIR && !ollie &&
            previousState == SkateState.GRIND && grindType == GrindType.BOARDSLIDE

    /** As for a boardslide. */
    val acrossTravel: Boolean
        get() = landingErrorDeg >= tricks.boardslideMinDeg && landingErrorDeg <= 180f - tricks.boardslideMinDeg

    /** Falling or rolling onto the grindable edge fast enough; the brake action and a hand on the board keep off it. */
    val canLockGrind: Boolean
        get() = nearGrindable && !intent.brakeAction && !grabbing.holds(this) &&
            speed >= grind.minEntrySpeed && verticalSpeed <= 0f

    val softenedImpact: Float get() = SkateSurfaceResponse.landingImpact(fallSpeed, responseSurface, surfaceResponse)

    /** Touching down now is a bail. */
    val trickUnfinished: Boolean get() = trick?.let { trickTime < secondsToCatch(it) } ?: false

    /** An ollie holds the board all along. */
    private fun secondsToCatch(trick: TrickType): Float =
        TrickClip.caughtAfter(popMarks).takeIf { trick != TrickType.OLLIE }
            ?: tricks.duration(trick)

    /** The button of the foot in front as he rolls is held; null when no foot's button is. */
    val mongoAsked: Boolean? get() = intent.pushFoot?.let { it.isMongo(preferredStance) != fakie }

    override val animationParameters: List<ParameterDef> get() = ANIMATION_PARAMETERS

    override val carrySide: CarrySide
        get() = if (preferredStance == PreferredStance.GOOFY) CarrySide.RIGHT else CarrySide.LEFT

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
        throwProgress = 1f
        throwSpeed = 0f
        throwClipTime = Float.NaN
        throwStep = 0f
        stepOff.stop()
        bailing.reset()
        landingCrooked = 0f
        skidding = false
        pushHeld = false
        stroke.reset()
        brakeHeld = false
        manualHeld = false
        requestedManual = null
        popStrength = 1f
        jumpPressed = false
        nearGrindable = false
        landingErrorDeg = 0f
        fakie = false
        spinTurn = 0f
        spinning = false
        spinWithTrick = true
        grindType = GrindType.FIFTY_FIFTY
        grindYaw = Float.NaN
        slidesBackFirst = false
        railSink = 0f
        manualType = ManualType.MANUAL
        manualAngle = 0f
        ollie = false
        move.zero()
        carve = 0f
        carveLead = 0f
        facing.reset()
        requestedTrick = null
        trickClip = null
        popMarks = emptyList()
        crouchTime = Float.NaN
        popClipTime = 0f
        trick = null
        trickTime = 0f
        grabbing.reset()
        grabbing.turned = false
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
        const val P_CARVE = "carve"
        const val P_BACKWARD = "backward"
        const val P_SPIN_LEAD = "spinLead"
        const val P_FOOT_SPEED = "footSpeed"
        const val P_LAND_CROOKED = "landCrooked"
        const val P_BAIL_SIDE = "bailSide"

        /** A bool: riding states with this as `mirrorBy` play mirrored for a goofy rider. */
        const val P_GOOFY = "goofy"

        /**
         * Units: `speed`, `verticalSpeed` (+ up) and `landImpact` in m/s, `airTime` in s, `manualBalance`, `turn` and
         * `carve` (+ toe side) -1..1, `backward` 0..1 and `spinLead` (+ left) -1..1 as in [SkateFacing],
         * `footSpeed` the m/s over the ground at which he gets on or off, `landCrooked` 0..1, `bailSide` -1..1 (the way
         * he leaves the board: 0 over an end, + over his toes).
         */
        val ANIMATION_PARAMETERS: List<ParameterDef> =
            listOf(
                P_SPEED, P_VERTICAL_SPEED, P_AIR_TIME, P_LAND_IMPACT, P_MANUAL_BALANCE, P_TURN, P_CARVE, P_BACKWARD,
                P_SPIN_LEAD, P_FOOT_SPEED, P_LAND_CROOKED, P_BAIL_SIDE,
            ).map { ParameterDef(it, ParameterType.FLOAT) }

        /** Copies: editing the component leaves [config] alone. */
        fun of(config: SkateControllerConfig = SkateControllerConfig()) = SkateStateComponent(
            input = config.input.copy(), push = config.push.copy(), ride = config.ride.copy(), air = config.air.copy(),
            grind = config.grind.copy(), manual = config.manual.copy(), bail = config.bail.copy(),
            tricks = config.tricks.deepCopy(), grab = config.grab.copy(), preferredStance = config.preferredStance,
            spotCamera = config.spotCamera.copy(), prediction = config.prediction.copy(),
            lookPreview = config.lookPreview.copy(),
            skeletonConfig = config.skeletonConfig, animations = config.animations,
            surfaceResponse = config.surfaceResponse.copy(),
        )
    }
}
