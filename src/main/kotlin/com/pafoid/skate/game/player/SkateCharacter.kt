package com.pafoid.skate.game.player

import com.pafoid.skate.engine.animation.graph.AnimParameters
import com.pafoid.skate.engine.animation.graph.ParameterDef
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.locomotionOf
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.Flick
import com.pafoid.skate.engine.gameplay.LocomotionStep
import com.pafoid.skate.engine.gameplay.MountMath
import com.pafoid.skate.engine.gameplay.MountRequest
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.game.input.SkateInputContext
import com.pafoid.skate.game.input.SkateIntent
import com.pafoid.skate.game.input.SkateTrickInput
import com.pafoid.skate.game.input.TrickStyle
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * One skater as its components (GPL-40e): riding state [skate], combo [comboState], trick reader [trickInput], mount
 * [rider] and on-foot [locomotion], with its [footIk] when it has one. A view that holds no state of its own, so the systems make one per frame
 * ([of]). [readIntent] is `SkateIntentSystem`'s work and [advance] `SkateStateSystem`'s; [update] runs both in that
 * order (tests and tools). While not [mounted] the skater walks with the engine's [LocomotionStep] on its
 * [locomotion]; mounted, it rides with [SkateStep].
 */
class SkateCharacter(
    val skate: SkateStateComponent,
    val comboState: SkateComboComponent,
    val trickInput: SkateTrickInputComponent,
    val rider: MountRiderComponent,
    val locomotion: LocomotionComponent,
    /** The feet planted on the ground while walking (optional): sinks them into a soft ground (GPL-59, ANI-50). */
    val footIk: FootIkComponent? = null,
) {
    /** The combo chain (GPL-23): tricks, grinds and manuals between two flat-ground landings. */
    val combo = ComboTracker(comboState)

    /** The tuning as a full character config (a copy: changing it changes nothing). */
    val config: SkateControllerConfig get() = skate.toConfig()

    /** On the board: the rider component's state. Getting on puts the board in IDLE. */
    var mounted: Boolean
        get() = rider.mounted
        set(value) {
            if (rider.mounted == value) return
            rider.mounted = value
            if (value) steps.get().force(skate, SkateState.IDLE)
        }

    /** Riding state (meaningful while [mounted]). */
    val current: SkateState get() = skate.state

    /** The state name shown and animated: the riding state on the board, the on-foot state off it. */
    val state: String get() = if (mounted) skate.state.name else locomotion.state.name

    /** Trick being done in the air, null when none. */
    val trick: TrickType? get() = skate.trick?.takeIf { mounted && skate.state == SkateState.AIR }

    /** Body spin turned so far in the current air (null: under 90°, or no pop). */
    val airSpin: BodySpin? get() = trick?.let { BodySpin.of(skate.spinTurn, skate.preferredStance) }

    /** Tricks landed cleanly so far and the last one, with its spin (for the HUD). */
    val landedTricks: Int get() = comboState.landedTricks
    val lastLanded: ComboMove.Air? get() = comboState.lastLanded
    val lastLandedTrick: TrickType? get() = lastLanded?.trick

    /** Rolling backward after a 180. */
    val fakie: Boolean get() = skate.fakie

    /** Grind or manual in progress (null: neither), named as on the HUD. */
    val balanceMove: ComboMove?
        get() = when (skate.state.takeIf { mounted }) {
            SkateState.GRIND -> ComboMove.Grind(skate.grindType)
            SkateState.MANUAL -> ComboMove.Manual(skate.manualType)
            else -> null
        }

    /** Manual balance from -1 to 1 (a bail at either end), null when not in a manual. */
    val manualBalance: Float?
        get() = if (mounted && skate.state == SkateState.MANUAL) {
            (skate.manualAngle / skate.manual.bailAngleDeg).coerceIn(-1f, 1f)
        } else null

    /** Current manual balance in degrees (positive = nose up too far). Stick forward corrects it. */
    val manualAngle: Float get() = skate.manualAngle

    /**
     * Board rotation of the trick in progress, in the board's frame (copied to [MountRiderComponent.mountSpin]), timed
     * by the trick flick's snap.
     */
    val mountSpin: Quaternionf?
        get() = trick?.let { t -> TrickSpin.of(t, trickProgress(t), snap = skate.tricks.trickFlick.snap) }

    /** The trick [t] from its pop (0) to its catch (1). */
    private fun trickProgress(t: TrickType): Float {
        val duration = skate.tricks.duration(t)
        return if (duration > 0f) skate.trickTime / duration else 1f
    }

    /**
     * The board's flick this frame (GPL-46) into [offset] (meters, heading frame) and [rotation] (board frame): the
     * pop flick plus, through a flip or shove-it, the trick flick over the trick's time. Zero off the board.
     */
    fun boardFlick(offset: Vector3f, rotation: Quaternionf) {
        skate.popFlick.pose(offset, rotation)
        val t = trick?.takeIf { it != TrickType.OLLIE } ?: return
        val profile = skate.tricks.trickFlick
        val progress = profile.durationSec.takeIf { it > 0f }?.let { skate.trickTime / it } ?: trickProgress(t)
        Flick.pose(profile, progress, flickOffset, flickRotation)
        offset.add(flickOffset)
        rotation.mul(flickRotation)
    }

    private val flickOffset = Vector3f()
    private val flickRotation = Quaternionf()

    val animationParameters: List<ParameterDef> get() = skate.animationParameters

    /**
     * What the rider asks for this frame (`SkateIntentSystem`): the mount toggle (applied by [advance]), the skate input
     * context while on the board (INP-10: the same keys push, manual and ollie), the control scheme's trick reading
     * (GPL-21) and the resulting [SkateStateComponent.intent].
     */
    fun readIntent(input: CharacterInput, dt: Float) {
        val request = MountMath.toggle(mounted, input.mountPressed, input.mountDistance, rider.range)
        val riding = when (request) {
            MountRequest.MOUNT -> true
            MountRequest.DISMOUNT -> false
            MountRequest.NONE -> mounted
        }
        SkateInputContext.sync(input.actions, riding)
        val scheme = trickInput.scheme
        val tricks = trickInput.reader.update(input.actions, input.move, scheme, dt)
        trickInput.frame = tricks
        skate.spinWithTrick = scheme.style == TrickStyle.FLICK_IT
        skate.intent = SkateIntent.read(input, skate.input, if (riding) tricks else SkateTrickInput.Frame())
        skate.mountRequest = request
    }

    /**
     * Applies the mount request, then walks or rides one frame (`SkateStateSystem`); returns the motion to apply. On a
     * slow surface (sand) below walking speed the skater steps off the board (GPL-49, human Q7: no bail).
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
            MountRequest.MOUNT -> mounted = true
            MountRequest.DISMOUNT -> mounted = false
            MountRequest.NONE -> {}
        }
        // GPL-49: deep snow slows walking; a soft ground lets the riding skater and its board sit lower.
        locomotion.speedScale = SkateSurfaceResponse.walkScale(surface, tuning)
        val sink = SkateSurfaceResponse.sink(surface, tuning)
        rider.sinkDepth = if (mounted) sink else 0f
        // GPL-59: on foot the feet go into sand, snow and mud; on the board the deck lock holds them.
        footIk?.sinkDepth = if (mounted) 0f else sink
        val motion = if (mounted) steps.get().update(skate, combo, input, dt) else walks.get().update(locomotion, input, dt)
        if (skate.ollie) skate.popFlick.play(skate.tricks.popFlick) else skate.popFlick.advance(dt)
        if (!mounted) skate.popFlick.stop()
        rider.mountSpin = mountSpin
        boardFlick(rider.mountFlickOffset, rider.mountFlickRotation)
        return motion.copy(mount = request)
    }

    /** Both systems' work for one frame, in engine order. */
    fun update(input: CharacterInput, dt: Float): CharacterMotion {
        readIntent(input, dt)
        return advance(input, dt)
    }

    /** Riding: falls off the board (BAIL) and may respawn once [BailTuning.recoverySec] is over. On foot: at once. */
    fun bail(): Float {
        if (!mounted) return 0f
        steps.get().force(skate, SkateState.BAIL)
        combo.bail()
        return skate.bail.recoverySec
    }

    /** Back at the respawn point, standing still on the board (or on foot) with no trick or air time left. */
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
        combo.reset()
        if (mounted) steps.get().force(skate, SkateState.IDLE)
        rider.mountSpin = null
        popFlick.stop()
        rider.mountFlickOffset.zero()
        rider.mountFlickRotation.identity()
        walks.get().respawn(locomotion)
    }

    /**
     * Writes the per-frame values ([SkateStateComponent.ANIMATION_PARAMETERS]) after [advance] through [setFloat]:
     * `SkateStateSystem` writes them to the `CharacterAnimationComponent`, which hands them to the animator.
     */
    fun writeAnimationParameters(setFloat: (String, Float) -> Unit) = with(skate) {
        setFloat(SkateStateComponent.P_SPEED, speed)
        setFloat(SkateStateComponent.P_VERTICAL_SPEED, verticalSpeed)
        setFloat(SkateStateComponent.P_AIR_TIME, airborneTime)
        setFloat(SkateStateComponent.P_LAND_IMPACT, landingImpact)
        setFloat(SkateStateComponent.P_MANUAL_BALANCE, (manualAngle / manual.bailAngleDeg).coerceIn(-1f, 1f))
        setFloat(SkateStateComponent.P_TURN, move.x.takeIf { it.isFinite() } ?: 0f)
    }

    /** The same values written straight to an animation controller's [parameters] (tests, tools). */
    fun writeAnimationParameters(parameters: AnimParameters) = writeAnimationParameters(parameters::setFloat)

    companion object {
        /** The rules hold no state between calls; one per thread. */
        private val steps = ThreadLocal.withInitial { SkateStep() }
        private val walks = ThreadLocal.withInitial { LocomotionStep() }

        /** [go]'s skater, or null unless it has all five components. */
        fun of(go: GameObject): SkateCharacter? {
            return SkateCharacter(
                go.getComponent<SkateStateComponent>() ?: return null,
                go.getComponent<SkateComboComponent>() ?: return null,
                go.getComponent<SkateTrickInputComponent>() ?: return null,
                go.getComponent<MountRiderComponent>() ?: return null,
                go.getComponent<LocomotionComponent>() ?: return null,
                go.getComponent<FootIkComponent>(),
            )
        }

        /** A skater made of fresh components filled from [config] (tests, tools). */
        fun standalone(config: SkateControllerConfig = SkateControllerConfig()) = SkateCharacter(
            SkateStateComponent.of(config), SkateComboComponent.of(config), SkateTrickInputComponent(),
            config.mountRider(), locomotionOf(config.onFoot), FootIkComponent(),
        )

        /**
         * The components a skater needs, filled from [config] (the Skater prefab adds them): the five of the view and
         * its [CharacterAnimationComponent] with [SkateControllerConfig.blendTimes].
         */
        fun components(config: SkateControllerConfig): List<Component> = standalone(config).let {
            listOf(it.skate, it.comboState, it.trickInput, it.rider, it.locomotion, CharacterAnimationComponent(config.blendTimes))
        }
    }
}
