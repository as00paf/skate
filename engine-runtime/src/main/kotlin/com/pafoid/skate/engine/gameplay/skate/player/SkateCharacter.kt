package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.engine.animation.ClipMark
import com.pafoid.skate.engine.animation.graph.ParameterDef
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.SkateTrickInputComponent
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.Flick
import com.pafoid.skate.engine.gameplay.LocomotionStep
import com.pafoid.skate.engine.gameplay.MountMath
import com.pafoid.skate.engine.gameplay.MountRequest
import com.pafoid.skate.engine.gameplay.skate.input.SkateInputContext
import com.pafoid.skate.engine.gameplay.skate.input.SkateIntent
import com.pafoid.skate.engine.gameplay.skate.input.SkateTrickInput
import com.pafoid.skate.engine.gameplay.skate.input.TrickStyle
import com.pafoid.skate.engine.gameplay.skate.prefabs.SkateboardShape
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import com.pafoid.skate.engine.getComponent
import org.joml.Quaternionf
import org.joml.Vector2f
import org.joml.Vector3f

/**
 * A view over a skater's components that holds no state of its own, so the systems make one per frame ([of]). Off the
 * board it walks with the engine's [LocomotionStep]; mounted, it rides with [SkateStep].
 */
class SkateCharacter(
    val skate: SkateStateComponent,
    val comboState: SkateComboComponent,
    val trickInput: SkateTrickInputComponent,
    val rider: MountRiderComponent,
    val locomotion: LocomotionComponent,
    /** Sinks the planted feet into soft ground. */
    val footIk: FootIkComponent? = null,
) {
    /** Null: no clips to follow. */
    private var animator: Animator? = null

    /** The marks of the clip an animation request plays. */
    private val marks: (String) -> List<ClipMark> = { animator?.marksOf(it).orEmpty() }

    /** Without it he never falls: he runs it out. */
    var ragdoll: RagdollComponent? = null
        private set

    private val onAndOff = OnAndOff(skate, rider, locomotion)

    internal val bails = BailRide(skate, rider, { ragdoll }) { steps.get().force(skate, SkateState.IDLE) }

    /** Tricks, grinds and manuals between two flat-ground landings. */
    val combo = ComboTracker(comboState)

    /** Getting on puts the board in IDLE. */
    var mounted: Boolean
        get() = rider.mounted
        set(value) {
            if (rider.mounted == value) return
            rider.mounted = value
            if (value) {
                bails.end()
                steps.get().force(skate, SkateState.IDLE)
            }
        }

    /** Meaningful while [mounted]. */
    val current: SkateState get() = skate.state

    /** The riding state on the board, the on-foot state off it. */
    val state: String
        get() = when {
            mounted -> skate.state.name
            skate.bailing.active -> Bail.NAME
            else -> locomotion.state.name
        }

    val trick: TrickType? get() = skate.trick?.takeIf { mounted && skate.state == SkateState.AIR }

    /** Null under 90°, or no pop. */
    val airSpin: BodySpin? get() = trick?.let { BodySpin.of(skate.spinTurn, skate.preferredStance) }

    val landedTricks: Int get() = comboState.landedTricks
    val lastLanded: ComboMove.Air? get() = comboState.lastLanded
    val lastLandedTrick: TrickType? get() = lastLanded?.trick

    val fakie: Boolean get() = skate.fakie

    /** Named as on the HUD. */
    val balanceMove: ComboMove?
        get() = when (skate.state.takeIf { mounted }) {
            SkateState.GRIND -> ComboMove.Grind(skate.grindType)
            SkateState.MANUAL -> ComboMove.Manual(skate.manualType)
            else -> null
        }

    /** -1 to 1 (a bail at either end); null outside a manual. */
    val manualBalance: Float?
        get() = if (mounted && skate.state == SkateState.MANUAL) {
            (skate.manualAngle / skate.manual.bailAngleDeg).coerceIn(-1f, 1f)
        } else null

    /** In the air, from the moment he reaches for the board. */
    val grab: GrabType? get() = skate.grabbing.type?.takeIf { mounted && skate.state == SkateState.AIR }

    /** Points so far of the [grab] he holds; they count once he lands. */
    val grabPoints: Int get() = if (grab == null) 0 else skate.grabbing.points(skate.grab)

    /** Degrees, + = nose up too far. Stick forward corrects it. */
    val manualAngle: Float get() = skate.manualAngle

    val goofy: Boolean get() = skate.preferredStance == PreferredStance.GOOFY

    /** Board frame, timed by the trick flick's snap. Goofy turns it the other way. */
    val mountSpin: Quaternionf?
        get() = trick?.let { t -> TrickSpin.of(t, trickProgress(t), snap = skate.tricks.trickFlick.snap) }
            ?.also { if (goofy) it.set(it.x, -it.y, -it.z, it.w) }

    /** 0 at the pop, 1 at the catch. */
    private fun trickProgress(t: TrickType): Float {
        val duration = skate.tricks.duration(t)
        return if (duration > 0f) skate.trickTime / duration else 1f
    }

    /** [offset] in metres in the heading frame, [rotation] in the board frame. Zero off the board. */
    fun boardFlick(offset: Vector3f, rotation: Quaternionf) {
        skate.popFlick.pose(offset, rotation)
        val t = trick?.takeIf { it != TrickType.OLLIE } ?: return
        val profile = skate.tricks.trickFlick
        val progress = profile.durationSec.takeIf { it > 0f }?.let { skate.trickTime / it } ?: trickProgress(t)
        Flick.pose(profile, progress, flickOffset, flickRotation)
        offset.add(flickOffset)
        rotation.mul(flickRotation)
    }

    /** The feet clear the board turning through the trick, then catch it. */
    private fun trickFeet() {
        val ik = footIk ?: return
        val t = trick
        val progress = t?.let(::trickProgress) ?: 0f
        ik.deckLift = TrickFeet.lift(t, progress, skate.tricks)
        ik.frontFootFlick = TrickFeet.frontFlick(t, progress, skate.tricks)
    }

    private val flickOffset = Vector3f()
    private val flickRotation = Quaternionf()

    val animationParameters: List<ParameterDef> get() = skate.animationParameters

    /**
     * `SkateIntentSystem`'s work; the mount toggle is applied by [advance]. The walking keys of this machine's player
     * do not ride: only the skate actions do.
     */
    fun readIntent(input: CharacterInput, dt: Float) {
        val bails = skate.bailing.active
        val asked = rider.requested.also { rider.requested = MountRequest.NONE }
        val scripted = if (bails) MountRequest.NONE else asked
        val pressed = input.mountPressed && !bails && !(mounted && rider.flight.thrown)
        val request = scripted.takeIf { it != MountRequest.NONE }
            ?: MountMath.toggle(mounted, pressed, input.mountDistance, rider.range)
        val riding = when (request) {
            MountRequest.MOUNT -> true
            MountRequest.DISMOUNT -> false
            MountRequest.NONE -> mounted
        }
        SkateInputContext.sync(input.actions, riding)
        val scheme = trickInput.scheme
        val generic = if (input.deviceMove) Vector2f() else input.move
        val goofy = skate.preferredStance == PreferredStance.GOOFY
        val steered = SkateIntent.rideMove(input.actions, generic)
        val tricks = trickInput.reader.update(input.actions, steered, scheme, dt, goofy)
        val lean = trickInput.reader.stickLean(scheme, balancing = skate.state == SkateState.MANUAL)
        val move = SkateIntent.rideMove(input.actions, generic, lean)
        trickInput.frame = tricks
        skate.spinWithTrick = scheme.style != TrickStyle.BUTTONS
        val ridden = input.copy(move = generic)
        val flicks = if (riding) tricks else SkateTrickInput.Frame()
        skate.intent = SkateIntent.read(ridden, skate.input, scheme, move, flicks)
        skate.mountRequest = request
    }

    /**
     * `SkateStateSystem`'s work. On a slow surface below walking speed the skater steps off the board, no bail. Deep
     * snow slows walking. On a soft ground the riding skater and its board sit lower; on foot only the feet sink, as
     * the deck lock holds them on the board.
     */
    fun advance(input: CharacterInput, dt: Float): CharacterMotion {
        val surface = skate.responseSurface
        val tuning = skate.surfaceResponse
        var request = skate.mountRequest
        skate.mountRequest = MountRequest.NONE
        if (request == MountRequest.NONE && mounted &&
            SkateSurfaceResponse.stepsOff(skate.state, input.grounded, input.horizontalSpeed, surface, tuning)
        ) {
            request = MountRequest.DISMOUNT
        }
        when (request) {
            MountRequest.MOUNT -> {
                mounted = true
                if (onAndOff.getOn(input, marks)) steps.get().force(skate, SkateState.THROW_DOWN)
            }
            MountRequest.DISMOUNT -> {
                onAndOff.getOff(input)
                mounted = false
            }
            MountRequest.NONE -> onAndOff.followThrow()
        }
        locomotion.speedScale = SkateSurfaceResponse.walkScale(surface, tuning)
        val sink = SkateSurfaceResponse.sink(surface, tuning)
        rider.sinkDepth = if (mounted) sink + skate.ontoRail(input, dt) else 0f
        footIk?.sinkDepth = if (mounted) 0f else sink
        val clip = skate.trickClip
        skate.grabbing.turned = animator?.stateMachine?.turned == true
        comboState.landedGrabs.clear()
        val rode = mounted
        val motion = move(input, dt)
        if (rode && !mounted) request = MountRequest.DISMOUNT
        rider.letsGo = mounted && skate.justOffTheRail()
        skate.followTrick(clip, marks, dt)
        if (!mounted) skate.popFlick.stop()
        rider.mountSpin = mountSpin
        boardFlick(rider.mountFlickOffset, rider.mountFlickRotation)
        trickFeet()
        SkateRideLook.carve(skate, input.horizontalSpeed, dt)
        skate.facing.update(skate, input, mounted, dt)
        return crouch(SkateRideLook.of(skate, motion, input.horizontalSpeed, mounted), dt).copy(mount = request)
    }

    private fun move(input: CharacterInput, dt: Float): CharacterMotion {
        val motion = if (mounted) {
            val rides = steps.get().update(skate, combo, input, dt) { stroke ->
                stroke.follow(animator, skate, trickInput.frame.crouch, dt)
            }
            val leaves = skate.state == SkateState.BAIL && Bail.RUN in skate.animations
            if (leaves) bails.leaveBoard(input, goofy, dt) else rides
        } else {
            bails.step(input, dt, onAndOff::walkOn) ?: onAndOff.step(input, dt)
                ?: walks.get().update(locomotion, input, dt)
        }
        animator?.everyFrame = mounted && skate.state == SkateState.PUSH
        return motion
    }

    /** As deep into its clip as the trick stick is pulled back. */
    private fun crouch(motion: CharacterMotion, dt: Float): CharacterMotion {
        val clip = skate.animations[CROUCH].takeIf { mounted && skate.state in CROUCHING }
        val held = trickInput.frame.crouch
        skate.crouchTime = TrickClip.crouching(skate.crouchTime, clip?.let(marks).orEmpty(), held, dt)
        if (skate.crouchTime.isNaN()) return motion
        return motion.copy(state = CROUCH, animation = clip, animationTime = skate.crouchTime)
    }

    /** Riding: falls off the board and may respawn after [BailTuning.recoverySec]. On foot: at once. */
    fun bail(): Float {
        if (!mounted) return 0f
        steps.get().force(skate, SkateState.BAIL)
        combo.bail()
        return skate.bail.recoverySec
    }

    fun respawn() = with(skate) {
        speed = 0f
        verticalSpeed = 0f
        airborneTime = 0f
        fallSpeed = 0f
        landingImpact = 0f
        manualAngle = 0f
        trick = null
        trickTime = 0f
        fakie = false
        spinTurn = 0f
        spinning = false
        grabbing.reset()
        combo.reset()
        bails.end()
        ragdoll?.takeIf { it.state == RagdollState.BLENDING }?.state = RagdollState.ANIMATED
        if (mounted) steps.get().force(skate, SkateState.IDLE)
        rider.mountSpin = null
        popFlick.stop()
        rider.mountFlickOffset.zero()
        rider.mountFlickRotation.identity()
        onAndOff.stop()
        walks.get().respawn(locomotion)
    }

    fun writeAnimationParameters(setFloat: (String, Float) -> Unit) = with(skate) {
        setFloat(SkateStateComponent.P_SPEED, speed)
        setFloat(SkateStateComponent.P_VERTICAL_SPEED, verticalSpeed)
        setFloat(SkateStateComponent.P_AIR_TIME, airborneTime)
        setFloat(SkateStateComponent.P_LAND_IMPACT, landingImpact)
        setFloat(SkateStateComponent.P_MANUAL_BALANCE, (manualAngle / manual.bailAngleDeg).coerceIn(-1f, 1f))
        setFloat(SkateStateComponent.P_TURN, move.x.takeIf { it.isFinite() } ?: 0f)
        setFloat(SkateStateComponent.P_CARVE, carve)
        setFloat(SkateStateComponent.P_BACKWARD, facing.backward)
        setFloat(SkateStateComponent.P_SPIN_LEAD, facing.spinLead)
        when {
            stepOff.active -> setFloat(SkateStateComponent.P_FOOT_SPEED, stepOff.speed)
            bailing.active -> setFloat(SkateStateComponent.P_FOOT_SPEED, bailing.speed)
            mounted -> setFloat(SkateStateComponent.P_FOOT_SPEED, throwSpeed)
        }
        setFloat(SkateStateComponent.P_LAND_CROOKED, landingCrooked)
        setFloat(SkateStateComponent.P_BAIL_SIDE, bailing.side)
    }

    companion object {
        private val CROUCHING = setOf(SkateState.IDLE, SkateState.PUSH, SkateState.RIDE, SkateState.MANUAL)

        /** The rules hold no state between calls; one per thread. */
        private val steps = ThreadLocal.withInitial { SkateStep() }
        private val walks = ThreadLocal.withInitial { LocomotionStep() }

        /** Null unless it has all five components. */
        fun of(go: GameObject): SkateCharacter? {
            return SkateCharacter(
                go.getComponent<SkateStateComponent>() ?: return null,
                go.getComponent<SkateComboComponent>() ?: return null,
                go.getComponent<SkateTrickInputComponent>() ?: return null,
                go.getComponent<MountRiderComponent>() ?: return null,
                go.getComponent<LocomotionComponent>() ?: return null,
                go.getComponent<FootIkComponent>(),
            ).also {
                it.animator = go.getComponent<Animator>()
                it.ragdoll = go.getComponent<RagdollComponent>()?.takeIf { ragdoll -> ragdoll.enabled }
            }
        }
    }
}

private const val CROUCH = "CROUCH"

/** Metres. */
private const val WHEELS_TO_TRUCKS = 0.029f
private const val WHEELS_TO_DECK = SkateboardShape.DECK_BOTTOM

/** Seconds. */
private const val CLEAR_OF_THE_RAIL = 0.1f

/** m/s. */
private const val OFF_THE_RAIL = 0.3f

private fun SkateStateComponent.justOffTheRail() =
    state == SkateState.AIR && previousState == SkateState.GRIND && stateTime < CLEAR_OF_THE_RAIL

/** Metres from the wheels up to what lies on a rail: the trucks, or the deck in a boardslide. Off it that eases out. */
private fun SkateStateComponent.ontoRail(input: CharacterInput, dt: Float): Float {
    val edge = input.grindEdge?.takeIf { state == SkateState.GRIND }
    val lies = when {
        edge == null -> 0f
        grindType == GrindType.BOARDSLIDE -> if (edge.fitsDeck) WHEELS_TO_DECK else 0f
        else -> if (edge.narrow) WHEELS_TO_TRUCKS else 0f
    }
    railSink = maxOf(lies, railSink - OFF_THE_RAIL * dt)
    return railSink
}

private fun SkateStateComponent.followTrick(before: String?, marks: (String) -> List<ClipMark>, dt: Float) {
    if (ollie || trickClip != before) popMarks = trickClip?.let { animations[it] }?.let(marks).orEmpty()
    if (ollie) popFlick.play(tricks.popFlick) else popFlick.advance(dt)
}
