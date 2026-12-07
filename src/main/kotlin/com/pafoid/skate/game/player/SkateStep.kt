package com.pafoid.skate.game.player

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.StateMachine
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs

/**
 * The riding rules (GPL-40e, the state machine and motion of the former `SkateBehavior`): advances a
 * [SkateStateComponent] and its [ComboTracker] by one frame from the rider's intent ([SkateStateComponent.intent])
 * and the body's [CharacterInput], and returns the motion to apply. All state is in the components: the
 * [StateMachine] is restored from the component on every call and written back, so one instance serves every skater
 * (main thread only). No ECS, window or GL.
 */
class SkateStep {

    private val machine = buildMachine()

    /** Advances a mounted skater [s] by [dt] and returns the motion to apply. */
    fun update(s: SkateStateComponent, combo: ComboTracker, input: CharacterInput, dt: Float): CharacterMotion {
        fill(s, input, dt)
        s.ollie = false
        restore(s)
        val before = machine.current
        machine.update(s, dt)
        save(s)
        val now = machine.current
        if (before != now) changed(s, combo, before, now)
        if (before == SkateState.AIR && now == SkateState.AIR) airTrick(s, dt)
        if (now == SkateState.MANUAL) updateManualBalance(s, dt)
        combo.update(dt)
        return solve(s, input, dt)
    }

    /** Puts [s] in [state] at once, running its enter hook (stepping on: IDLE; a bail: BAIL). */
    fun force(s: SkateStateComponent, state: SkateState) {
        restore(s)
        machine.force(state, s)
        save(s)
    }

    private fun restore(s: SkateStateComponent) = machine.restore(s.state, s.stateTime, s.previousState)

    private fun save(s: SkateStateComponent) {
        s.state = machine.current
        s.stateTime = machine.timeInState
        s.previousState = machine.previous
    }

    /** Feeds the combo (GPL-23): a landed trick, then the grind or manual it led into, or a flat landing. */
    private fun changed(s: SkateStateComponent, combo: ComboTracker, from: SkateState, to: SkateState) {
        if (from == SkateState.AIR) {
            s.landingImpact = s.fallSpeed
            land(s, combo, to)
        }
        when (to) {
            SkateState.BAIL -> {
                s.fakie = false
                combo.bail()
            }
            SkateState.GRIND -> combo.add(ComboMove.Grind(s.grindType))
            SkateState.MANUAL -> combo.add(ComboMove.Manual(s.manualType))
            SkateState.IDLE, SkateState.PUSH, SkateState.RIDE ->
                if (from == SkateState.AIR || from == SkateState.MANUAL) combo.touchedFlat()
            SkateState.AIR -> {}
        }
    }

    private fun fill(s: SkateStateComponent, input: CharacterInput, dt: Float) = with(s) {
        val intent = s.intent
        speed = input.horizontalSpeed
        verticalSpeed = input.verticalSpeed
        grounded = input.grounded
        airborneTime = if (input.grounded) 0f else airborneTime + dt
        // Kept through the touchdown frame (the AIR state still decides the landing), cleared once back on the ground.
        fallSpeed = when {
            !input.grounded -> maxOf(fallSpeed, -input.verticalSpeed)
            state == SkateState.AIR -> maxOf(fallSpeed, -input.verticalSpeed)
            else -> 0f
        }
        pushHeld = intent.pushHeld
        manualHeld = intent.manualHeld
        // A trick from the scheme pops like an ollie; the AIR state then knows which trick it is.
        jumpPressed = intent.olliePressed || intent.trick != null
        requestedTrick = intent.trick
        move.set(intent.move)
        nearGrindable = input.groundTag == PrefabsGenerator.GRINDABLE_TAG
        landingErrorDeg = if (input.velocityYaw.isNaN()) 0f
        else Math.toDegrees(abs(MotionMath.wrapAngle(input.velocityYaw - input.yaw)).toDouble()).toFloat()
    }

    /** In the air: the trick goes on; a flip asked after the pop (THPS, or off a ledge) replaces a plain ollie. */
    private fun airTrick(s: SkateStateComponent, dt: Float) = with(s) {
        trickTime += dt
        val asked = requestedTrick ?: return@with
        if (asked != TrickType.OLLIE && (trick == null || trick == TrickType.OLLIE)) {
            trick = asked
            trickTime = 0f
        }
    }

    /**
     * Touchdown: a trick that was finished joins the combo with its body spin (a bail does not); the board is caught
     * either way. Landing backward on the ground rides fakie.
     */
    private fun land(s: SkateStateComponent, combo: ComboTracker, to: SkateState) = with(s) {
        val done = trick
        if (done != null && to != SkateState.BAIL) {
            val move = ComboMove.Air(done, BodySpin.of(spinTurn, preferredStance))
            combo.state.landedTricks++
            combo.state.lastLanded = move
            combo.add(move)
        }
        if (to != SkateState.BAIL && to != SkateState.GRIND) fakie = landingErrorDeg > 90f
        trick = null
        trickTime = 0f
        spinTurn = 0f
        spinning = false
    }

    private fun updateManualBalance(s: SkateStateComponent, dt: Float) {
        val m = s.manual
        val lean = s.move.y
        // A nose manual tips the other way: stick back corrects it.
        val sign = if (s.manualType == ManualType.NOSE_MANUAL) -1f else 1f
        val correction = if (abs(lean) > s.input.moveDeadZone) sign * lean * m.balanceGain else 0f
        val drift = if (s.manualAngle == 0f) 1f else s.manualAngle
        s.manualAngle += (drift * m.instability - correction) * dt
    }

    private fun solve(s: SkateStateComponent, input: CharacterInput, dt: Float): CharacterMotion {
        val state = s.state
        val ride = s.ride
        val speed = input.horizontalSpeed
        val turnRate = MotionMath.lerpClamped(speed, ride.slowSpeed, ride.fastSpeed, ride.turnRateSlow, ride.turnRateFast)
        val steered = input.yaw - s.move.x * turnRate * dt
        val impulse = if (s.ollie) Vector3f(0f, s.air.ollieImpulse, 0f) else null
        val clip = s.animations[state.name]
        val surface = s.responseSurface
        val response = s.surfaceResponse

        // Fakie: the board rolls the way the rider's back faces.
        val travelOffset = if (s.fakie) PI.toFloat() else 0f
        fun rolling(newSpeed: Float, yaw: Float, travelYaw: Float = yaw + travelOffset) = CharacterMotion(
            state = state.name,
            horizontalVelocity = MotionMath.directionOfYaw(travelYaw).mul(newSpeed),
            targetYaw = yaw,
            snapYaw = true,
            animation = clip,
        )

        return when (state) {
            SkateState.IDLE -> CharacterMotion(state.name, animation = clip, impulse = impulse)
            // GPL-49: the surface slows the wheels, and a slippery one lets the carve slide (travel lags the heading).
            SkateState.PUSH, SkateState.RIDE, SkateState.MANUAL -> {
                val pushed = if (state == SkateState.PUSH && SkateSurfaceResponse.canPush(surface)) {
                    MotionMath.approach(speed, s.push.maxSpeed, s.push.acceleration * dt)
                } else {
                    // Stick back balances a nose manual instead of braking.
                    val noseManual = state == SkateState.MANUAL && s.manualType == ManualType.NOSE_MANUAL
                    val braking = !noseManual && s.move.y < -s.input.pushStickThreshold
                    val decel = if (braking) ride.brakeDecel else ride.rollingDrag
                    MotionMath.approach(speed, 0f, decel * dt)
                }
                val travel = SkateSurfaceResponse.travelYaw(steered + travelOffset, input.velocityYaw, surface, response, dt)
                rolling(SkateSurfaceResponse.roll(pushed, surface, response, dt), steered, travel)
            }
            // Along the rail the way the board came in: a boardslide sits across its travel.
            SkateState.GRIND -> rolling(speed, input.yaw, input.velocityYaw.takeIf { it.isFinite() } ?: (input.yaw + travelOffset))
            SkateState.AIR -> {
                val rate = if (s.spinning) s.tricks.spinTurnRate else s.air.airTurnRate
                val turn = -s.move.x * rate * dt
                if (s.trick != null) s.spinTurn += turn
                CharacterMotion(state.name, targetYaw = input.yaw + turn, snapYaw = true, impulse = impulse, animation = clip)
            }
            SkateState.BAIL -> rolling(MotionMath.approach(speed, 0f, s.bail.drag * dt), input.yaw)
        }
    }

    private fun buildMachine(): StateMachine<SkateState, SkateStateComponent> {
        val onGround = listOf(SkateState.IDLE, SkateState.PUSH, SkateState.RIDE)

        return StateMachine<SkateState, SkateStateComponent>(SkateState.IDLE).apply {
            onEnter(SkateState.AIR) { c ->
                c.ollie = c.jumpPressed && (c.grounded || previous == SkateState.GRIND)
                c.trick = if (c.ollie) c.requestedTrick ?: TrickType.OLLIE else null
                c.trickTime = 0f
                c.spinTurn = 0f
                c.spinning = c.ollie && abs(c.move.x) > c.tricks.spinStickThreshold &&
                    (c.requestedTrick == null || c.spinWithTrick)
            }
            onEnter(SkateState.MANUAL) {
                it.manualAngle = 0f
                it.manualType = if (it.move.y >= it.tricks.leanThreshold) ManualType.NOSE_MANUAL else ManualType.MANUAL
            }
            onEnter(SkateState.GRIND) { it.grindType = GrindType.of(it.move.y, it.landingErrorDeg, it.tricks) }

            // Airborne and grind entry
            (onGround + SkateState.MANUAL).forEach { from ->
                transition(from, SkateState.AIR, 20) { it.grounded && it.jumpPressed }
                transition(from, SkateState.AIR, 10) { !it.grounded && it.airborneTime > it.air.coyoteTime }
            }
            transition(SkateState.RIDE, SkateState.GRIND, 15) { it.nearGrindable && it.speed >= it.grind.minEntrySpeed }
            // Only on the way down: an ollie out of a grind must not lock straight back onto the rail.
            transition(SkateState.AIR, SkateState.GRIND, 15) { it.canLockGrind }
            transition(SkateState.GRIND, SkateState.BAIL, 20) { it.speed < it.grind.minHoldSpeed }
            transition(SkateState.GRIND, SkateState.AIR, 10) {
                it.jumpPressed || !it.nearGrindable || timeInState >= it.grind.maxDurationSec
            }

            // Landing
            val landed = { c: SkateStateComponent -> c.grounded && timeInState >= c.air.minAirTime }
            // Backward (fakie) counts as straight; a board across a rail locks into a boardslide instead.
            transition(SkateState.AIR, SkateState.BAIL, 20) {
                landed(it) && (it.softenedImpact >= it.air.bailImpactSpeed || it.trickUnfinished ||
                    (it.straightErrorDeg > it.air.landingToleranceDeg && !(it.canLockGrind && it.acrossTravel)))
            }
            transition(SkateState.AIR, SkateState.RIDE, 10) { landed(it) && it.speed >= it.ride.idleSpeed }
            transition(SkateState.AIR, SkateState.IDLE, 5) { landed(it) }

            // Ground movement
            // A push needs a pushable surface (GPL-49): on deep snow or sand the skater rolls on what it has.
            val pushing = { c: SkateStateComponent -> c.pushHeld && SkateSurfaceResponse.canPush(c.responseSurface) }
            transition(SkateState.IDLE, SkateState.PUSH) { pushing(it) && it.speed < it.push.maxSpeed }
            transition(SkateState.IDLE, SkateState.RIDE) { it.speed >= it.ride.idleSpeed }
            transition(SkateState.PUSH, SkateState.RIDE) { it.speed >= it.push.maxSpeed || (!pushing(it) && it.speed >= it.ride.idleSpeed) }
            transition(SkateState.PUSH, SkateState.IDLE) { !pushing(it) && it.speed < it.ride.idleSpeed }
            transition(SkateState.RIDE, SkateState.PUSH) { pushing(it) && it.speed < it.push.maxSpeed }
            transition(SkateState.RIDE, SkateState.IDLE) { !it.pushHeld && it.speed < it.ride.idleSpeed }

            // Manual
            transition(SkateState.RIDE, SkateState.MANUAL, 8) { it.grounded && it.manualHeld && it.speed >= it.manual.minSpeed }
            transition(SkateState.MANUAL, SkateState.BAIL, 20) { abs(it.manualAngle) >= it.manual.bailAngleDeg }
            transition(SkateState.MANUAL, SkateState.RIDE, 5) { !it.manualHeld }

            // Bail recovery
            transition(SkateState.BAIL, SkateState.IDLE) { timeInState >= it.bail.recoverySec }
        }
    }
}
