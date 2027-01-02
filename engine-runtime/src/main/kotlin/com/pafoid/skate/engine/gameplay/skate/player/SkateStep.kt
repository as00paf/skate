package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.StateMachine
import com.pafoid.skate.engine.gameplay.SurfaceRide
import com.pafoid.skate.engine.gameplay.ground.GroundMath
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/**
 * All state is in the components: the [StateMachine] is restored from the component on every call and written back,
 * so one instance serves every skater (main thread only).
 */
class SkateStep {

    private val machine = buildMachine()

    /** [push] moves a push on by the clip that plays, or by its own clock. */
    fun update(
        s: SkateStateComponent, combo: ComboTracker, input: CharacterInput, dt: Float,
        push: (PushStroke) -> Unit,
    ): CharacterMotion {
        fill(s, input, dt)
        if (s.state == SkateState.PUSH) push(s.stroke) else s.stroke.drop()
        s.ollie = false
        restore(s)
        val before = machine.current
        machine.update(s, dt)
        save(s)
        val now = machine.current
        if (before != now) changed(s, combo, before, now)
        if (before == SkateState.AIR && now == SkateState.AIR) {
            airTrick(s, dt)
            s.grabbing.update(s, input.landingIn, dt)
            s.popClipTime = TrickClip.airborne(s.popClipTime, s.popMarks, input.landingIn, dt)
        }
        if (now == SkateState.MANUAL) updateManualBalance(s, dt)
        combo.update(dt)
        val motion = popLook(s, solve(s, input, dt))
        val droppedOff = before == SkateState.GRIND && now == SkateState.AIR && s.intent.brakeAction && !s.ollie
        return if (droppedOff) motion.copy(impulse = dropOff(s, input)) else motion
    }

    /** To the side steered to, else in front of the rider. */
    private fun dropOff(s: SkateStateComponent, input: CharacterInput): Vector3f {
        val travel = input.velocityYaw.takeIf { it.isFinite() } ?: input.yaw
        val toes = if ((s.preferredStance == PreferredStance.GOOFY) != s.fakie) -1f else 1f
        val side = if (abs(s.move.x) > s.input.moveDeadZone) sign(s.move.x) else toes
        return MotionMath.directionOfYaw(travel - side * (PI / 2).toFloat()).mul(s.grind.dropOffImpulse)
            .add(0f, s.grind.dropOffImpulse * DROP_OFF_LIFT, 0f)
    }

    /** A grab goes before the trick it follows. Without a clip for it, the board of a trick is turned by code. */
    private fun popLook(s: SkateStateComponent, motion: CharacterMotion): CharacterMotion {
        if (s.state != SkateState.AIR) return motion
        val grab = s.grabbing.look?.let(s.animations::get)
        return if (grab == null) {
            trickLook(s, motion)
        } else {
            motion.copy(animation = grab, animationTime = if (s.grabbing.over) Float.NaN else s.grabbing.time)
        }
    }

    private fun trickLook(s: SkateStateComponent, motion: CharacterMotion): CharacterMotion {
        val own = s.trickClip?.takeIf { it in s.animations }
        val look = own ?: TRICK.takeIf { s.trick != null && it in s.animations } ?: SkateState.AIR.name
        return motion.copy(
            animation = s.animations[look],
            animationTime = if (own != null && s.popMarks.isNotEmpty()) s.popClipTime else Float.NaN,
        )
    }

    /** Runs the state's enter hook. */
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

    /** A landed trick, then the grind or manual it led into, or a flat landing. */
    private fun changed(s: SkateStateComponent, combo: ComboTracker, from: SkateState, to: SkateState) {
        if (to == SkateState.BAIL) s.bailing.cause = causeOf(s, from)
        if (from == SkateState.AIR) {
            s.landingImpact = s.fallSpeed
            s.bailing.impact = s.fallSpeed
            s.landingCrooked = ((s.straightErrorDeg - STRAIGHT) / (CROOKED - STRAIGHT)).coerceIn(0f, 1f)
            s.skidding = s.landingCrooked > 0f && to != SkateState.BAIL && to != SkateState.GRIND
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
            SkateState.AIR, SkateState.THROW_DOWN -> {}
        }
    }

    /** Before [land] forgets the trick. */
    private fun causeOf(s: SkateStateComponent, from: SkateState): BailCause = when {
        from == SkateState.GRIND -> BailCause.STALLED
        from == SkateState.MANUAL && (s.manualAngle > 0f) == (s.manualType == ManualType.MANUAL) -> BailCause.FELL_BACK
        from == SkateState.MANUAL -> BailCause.FELL_FORWARD
        from != SkateState.AIR -> BailCause.KNOCKED_OFF
        s.softenedImpact >= s.air.bailImpactSpeed -> BailCause.LANDED_HARD
        s.trickUnfinished -> BailCause.TRICK_MISSED
        s.grabbing.holds(s) -> BailCause.HELD_ON
        else -> BailCause.LANDED_SIDEWAYS
    }

    /**
     * The fall speed is kept through the touchdown frame, as the AIR state still decides the landing. A scheme's trick
     * pops like an ollie, except in the air.
     */
    private fun fill(s: SkateStateComponent, input: CharacterInput, dt: Float) = with(s) {
        val intent = s.intent
        speed = input.horizontalSpeed
        verticalSpeed = input.verticalSpeed
        grounded = input.grounded
        airborneTime = if (input.grounded) 0f else airborneTime + dt
        fallSpeed = when {
            !input.grounded -> maxOf(fallSpeed, -input.verticalSpeed)
            state == SkateState.AIR -> maxOf(fallSpeed, -input.verticalSpeed)
            else -> 0f
        }
        pushHeld = intent.pushHeld
        brakeHeld = intent.brakeHeld
        manualHeld = intent.manualHeld
        requestedManual = intent.manual
        jumpPressed = intent.olliePressed || intent.trick != null
        popStrength = intent.popStrength
        requestedTrick = intent.trick ?: intent.airTrick
        move.set(intent.move)
        nearGrindable = input.groundTag == PrefabsGenerator.GRINDABLE_TAG &&
            (state == SkateState.GRIND || reaches(input))
        val travelYaw = if (onSteep(input)) landOnSteep(s, input) else input.velocityYaw
        landingErrorDeg = if (travelYaw.isNaN()) {
            0f
        } else {
            Math.toDegrees(abs(MotionMath.wrapAngle(travelYaw - input.yaw)).toDouble()).toFloat()
        }
    }

    /** A rail farther below him than he falls in a moment waits: he is still in the air. */
    private fun reaches(input: CharacterInput): Boolean {
        val below = input.grindEdge?.below ?: return true
        return below <= RAIL_REACH - input.verticalSpeed * RAIL_SECONDS
    }

    private fun onSteep(input: CharacterInput): Boolean = input.grounded && SurfaceRide.isSteep(input.groundNormal)

    /** Falling along a wall is no impact, and it takes him down the wall: the way he then goes. */
    private fun landOnSteep(s: SkateStateComponent, input: CharacterInput): Float {
        val velocity = Vector3f(input.horizontalVelocity.x, input.verticalSpeed, input.horizontalVelocity.y)
        val into = velocity.dot(input.groundNormal)
        if (s.state == SkateState.AIR) s.fallSpeed = (-into).coerceAtLeast(0f)
        velocity.fma(-into, input.groundNormal)
        val moves = GroundMath.horizontalLength(velocity.x, velocity.z) > STILL
        return if (moves) atan2(velocity.x, velocity.z) else Float.NaN
    }

    /** A flip asked after the pop (THPS, or off a ledge) replaces a plain ollie, but not with a hand on the board. */
    private fun airTrick(s: SkateStateComponent, dt: Float) = with(s) {
        trickTime += dt
        val asked = requestedTrick?.takeIf { grabbing.type == null } ?: return@with
        if (asked != TrickType.OLLIE && (trick == null || trick == TrickType.OLLIE)) {
            trickClip = TrickClip.askedInTheAir(asked, popClipTime.takeIf { trick != null }, animations)
            if (trickClip != asked.name) popClipTime = 0f
            trick = asked
            grabbing.over = false
            trickTime = popClipTime
        }
    }

    /** A finished trick joins the combo with its spin, then the grabs; a bail does not. Backward is fakie. */
    private fun land(s: SkateStateComponent, combo: ComboTracker, to: SkateState) = with(s) {
        val done = trick
        if (done != null && to != SkateState.BAIL) {
            val move = ComboMove.Air(done, BodySpin.of(spinTurn, preferredStance))
            combo.state.landedTricks++
            combo.state.lastLanded = move
            combo.add(move)
        }
        if (to != SkateState.BAIL) {
            grabbing.letGo(grab)
            grabbing.done.forEach(combo::add)
            combo.state.landedGrabs += grabbing.done
        }
        grabbing.reset()
        if (to != SkateState.BAIL && to != SkateState.GRIND) fakie = landingErrorDeg > 90f
        trick = null
        trickTime = 0f
        spinTurn = 0f
        spinning = false
    }

    /** A nose manual tips the other way: stick back corrects it. */
    private fun updateManualBalance(s: SkateStateComponent, dt: Float) {
        val m = s.manual
        val lean = s.move.y
        val sign = if (s.manualType == ManualType.NOSE_MANUAL) -1f else 1f
        val correction = if (abs(lean) > s.input.moveDeadZone) sign * lean * m.balanceGain else 0f
        val drift = if (s.manualAngle == 0f) 1f else s.manualAngle
        s.manualAngle += (drift * m.instability - correction) * dt
    }

    /**
     * A slippery surface lets the carve slide, so travel lags the heading. On the keyboard S both brakes and balances a
     * nose manual; balancing wins.
     */
    private fun solve(s: SkateStateComponent, input: CharacterInput, dt: Float): CharacterMotion {
        val state = s.state
        val ride = s.ride
        val speed = input.horizontalSpeed
        val turnRate = MotionMath.lerpClamped(speed, ride.slowSpeed, ride.fastSpeed, ride.turnRateSlow, ride.turnRateFast)
        val travelOffset = if (s.fakie) PI.toFloat() else 0f
        val slip = SurfaceRide.slip(input.groundNormal, input.yaw + travelOffset, speed, input.gravity) * dt
        fun turned(angle: Float) = SurfaceRide.turned(input.groundNormal, input.yaw, angle + slip)
        val impulse = if (s.ollie) Vector3f(0f, s.air.ollieImpulse * s.popStrength, 0f) else null
        val clip = s.animations[state.name]
        val surface = s.responseSurface
        val response = s.surfaceResponse

        fun rolling(newSpeed: Float, yaw: Float, travelYaw: Float = yaw + travelOffset) = CharacterMotion(
            state = state.name,
            horizontalVelocity = MotionMath.directionOfYaw(travelYaw).mul(newSpeed),
            targetYaw = yaw,
            snapYaw = true,
            animation = clip,
        )

        return when (state) {
            SkateState.IDLE, SkateState.PUSH, SkateState.RIDE, SkateState.MANUAL -> {
                val carved = turned(if (state == SkateState.IDLE) 0f else -s.move.x * turnRate * dt)
                val skid = skid(s, input, carved + travelOffset, dt)
                val yaw = carved + skid
                val signed = rolled(s, input, yaw + travelOffset, dt)
                val newSpeed = undamped(SkateSurfaceResponse.roll(abs(signed), surface, response, dt), input, dt)
                val ahead = yaw + travelOffset
                if (signed < 0f) {
                    s.fakie = !s.fakie
                    rolling(newSpeed, yaw, ahead + PI.toFloat())
                } else {
                    val grips = SkateSurfaceResponse.travelYaw(ahead, input.velocityYaw, surface, response, dt)
                    rolling(newSpeed, yaw, if (s.skidding) input.velocityYaw - skid else grips)
                }
            }
            SkateState.GRIND -> {
                val travel = input.velocityYaw.takeIf { it.isFinite() } ?: (input.yaw + travelOffset)
                grind(s, input, travel, dt).copy(animation = clip)
            }
            SkateState.AIR -> {
                val rate = if (s.spinning) s.tricks.spinTurnRate else s.air.airTurnRate
                val turn = -s.move.x * rate * dt
                if (s.trick != null) s.spinTurn += turn
                val yaw = input.yaw + turn + straightened(s, input, travelOffset, dt)
                CharacterMotion(state.name, targetYaw = yaw, snapYaw = true, impulse = impulse, animation = clip)
            }
            SkateState.THROW_DOWN -> {
                val travel = input.velocityYaw.takeIf { it.isFinite() } ?: input.yaw
                val heading = if (s.throwSpeed >= ride.idleSpeed) travel else input.yaw
                val throwClip = clip ?: DEFAULT_SKATE_ANIMATIONS[state.name]
                val hop = HOP_FROM + (HOP_TO - HOP_FROM) * s.throwProgress
                CharacterMotion(
                    state.name,
                    horizontalVelocity = MotionMath.directionOfYaw(heading).mul(s.throwSpeed + s.throwStep),
                    targetYaw = heading,
                    yawRate = THROW_YAW_RATE,
                    animation = throwClip,
                    animationTime = if (throwClip == STAND_IN_CLIP) hop else s.throwClipTime,
                )
            }
            SkateState.BAIL -> if (onSteep(input)) {
                CharacterMotion(state.name, animation = clip)
            } else {
                rolling(MotionMath.approach(speed, 0f, s.bail.drag * dt), input.yaw)
            }
        }
    }

    /** Radians the board turns now toward where he goes; he comes as far toward the board. */
    private fun skid(s: SkateStateComponent, input: CharacterInput, ahead: Float, dt: Float): Float {
        if (!s.skidding) return 0f
        val off = MotionMath.wrapAngle(input.velocityYaw - ahead)
        s.skidding = input.grounded && !onSteep(input) && abs(off) > SQUARE && abs(off) < PI / 2
        return if (s.skidding) off * (SKID_RATE * dt).coerceAtMost(HALF) else 0f
    }

    /** Off the end of a boardslide the board turns back along his way; popped off it, turning is up to him. */
    private fun straightened(s: SkateStateComponent, input: CharacterInput, travelOffset: Float, dt: Float): Float {
        if (!s.leavesSliding || input.velocityYaw.isNaN()) return 0f
        return MotionMath.wrapAngle(input.velocityYaw - travelOffset - input.yaw) * (RAIL_SQUARE * dt).coerceAtMost(1f)
    }

    /**
     * Going [travel], he comes over the middle of the rail and follows it, and the board turns along it, or across it
     * in a boardslide. On a ledge wide enough to stand on he keeps the way he came.
     */
    private fun grind(s: SkateStateComponent, input: CharacterInput, travel: Float, dt: Float): CharacterMotion {
        val slides = s.grindType == GrindType.BOARDSLIDE
        if (s.grindYaw.isNaN()) {
            s.grindYaw = travel
            val toLeft = sin(travel - input.yaw) > 0f
            s.slidesBackFirst = slides && toLeft != (s.preferredStance == PreferredStance.GOOFY)
        }
        if (input.grindEdge?.narrow != false) s.grindYaw = MotionMath.smoothAngle(s.grindYaw, travel, RAIL_TURN, dt)
        val along = MotionMath.directionOfYaw(s.grindYaw)
        val aside = Vector3f(input.grindEdge?.aside ?: Vector3f()).let { it.fma(-it.dot(along), along) }.mul(RAIL_PULL)
        if (aside.length() > MOST_PULL) aside.normalize(MOST_PULL)
        val off = s.grindYaw + (if (slides) PI.toFloat() / 2f else 0f) - input.yaw
        val turn = MotionMath.wrapAngle(2f * off) / 2f
        return CharacterMotion(
            state = s.state.name,
            horizontalVelocity = along.mul(input.horizontalSpeed * cos(travel - s.grindYaw)).add(aside),
            targetYaw = input.yaw + turn * (RAIL_SQUARE * dt).coerceAtMost(1f),
            snapYaw = true,
        )
    }

    /**
     * The speed toward [travel] after [dt] seconds of slope, wheels, brake and push; below 0 he rolls back. A brake
     * holds a board that stands on any slope but a wall.
     */
    private fun rolled(s: SkateStateComponent, input: CharacterInput, travel: Float, dt: Float): Float {
        val noseManual = s.state == SkateState.MANUAL && s.manualType == ManualType.NOSE_MANUAL
        val braking = s.state != SkateState.PUSH && !noseManual && s.brakeHeld
        if (braking && input.horizontalSpeed < s.ride.idleSpeed && !onSteep(input)) return 0f
        val pull = SurfaceRide.pull(input.groundNormal, travel, input.gravity)
        val sloped = input.horizontalSpeed + pull * dt
        val slowed = if (braking) MotionMath.approach(sloped, 0f, s.ride.brakeDecel * dt) else s.ride.rolled(sloped, dt)
        val pushed = s.push.pushed(slowed, s.stroke.share, s.stroke.mongo)
        val steepestHold = input.gravity * sin(Math.toRadians(s.push.holdSlopeDeg.toDouble())).toFloat()
        val footHolds = s.state == SkateState.PUSH && -pull <= steepestHold
        return if (footHolds) maxOf(pushed, 0f) else pushed
    }

    /** Only the wheels and the air slow a board: what the body loses by itself until the next step is added back. */
    private fun undamped(speed: Float, input: CharacterInput, dt: Float): Float =
        speed / (1f - input.linearDamping.coerceIn(0f, MOST_DAMPING)).pow(dt)

    /**
     * A grind locks only on the way down, so an ollie out of one does not lock straight back. Landing backward (fakie)
     * counts as straight, and a board across a rail locks into a boardslide instead of bailing. On deep snow or sand
     * there is no push. A push once begun ends at its toe-off, unless he does something else.
     */
    private fun buildMachine(): StateMachine<SkateState, SkateStateComponent> {
        val onGround = listOf(SkateState.IDLE, SkateState.PUSH, SkateState.RIDE)

        return StateMachine<SkateState, SkateStateComponent>(SkateState.IDLE).apply {
            onEnter(SkateState.AIR) { c ->
                c.grabbing.reset()
                c.ollie = c.jumpPressed && (c.grounded || previous == SkateState.GRIND)
                c.trick = if (c.ollie) c.requestedTrick ?: TrickType.OLLIE else null
                c.trickClip = c.trick?.name
                c.popMarks = emptyList()
                c.popClipTime = 0f
                c.trickTime = 0f
                c.spinTurn = 0f
                c.spinning = c.ollie && abs(c.move.x) > c.tricks.spinStickThreshold &&
                    (c.requestedTrick == null || c.spinWithTrick)
            }
            onEnter(SkateState.MANUAL) {
                it.manualAngle = 0f
                it.manualType = it.requestedManual
                    ?: if (it.move.y >= it.tricks.leanThreshold) ManualType.NOSE_MANUAL else ManualType.MANUAL
            }
            onEnter(SkateState.GRIND) {
                it.grindType = GrindType.of(it.move.y, it.landingErrorDeg, it.tricks)
                it.grindYaw = Float.NaN
                it.slidesBackFirst = false
            }

            (onGround + SkateState.MANUAL).forEach { from ->
                transition(from, SkateState.AIR, 20) { it.grounded && it.jumpPressed }
                transition(from, SkateState.AIR, 10) { !it.grounded && it.airborneTime > it.air.coyoteTime }
            }
            transition(SkateState.RIDE, SkateState.GRIND, 15) {
                it.nearGrindable && !it.intent.brakeAction && it.speed >= it.grind.minEntrySpeed
            }
            transition(SkateState.AIR, SkateState.GRIND, 15) { it.canLockGrind }
            transition(SkateState.GRIND, SkateState.BAIL, 20) { it.speed < it.grind.minHoldSpeed }
            transition(SkateState.GRIND, SkateState.AIR, 10) {
                it.jumpPressed || it.intent.brakeAction || !it.nearGrindable || timeInState >= it.grind.maxDurationSec
            }

            val landed = { c: SkateStateComponent -> c.grounded && timeInState >= c.air.minAirTime }
            transition(SkateState.AIR, SkateState.BAIL, 20) {
                landed(it) && (it.softenedImpact >= it.air.bailImpactSpeed || it.trickUnfinished ||
                    it.grabbing.holds(it) ||
                    (it.straightErrorDeg > it.air.landingToleranceDeg && !(it.canLockGrind && it.acrossTravel)))
            }
            transition(SkateState.AIR, SkateState.RIDE, 10) { landed(it) && it.speed >= it.ride.idleSpeed }
            transition(SkateState.AIR, SkateState.IDLE, 5) { landed(it) }

            push()
            transition(SkateState.IDLE, SkateState.RIDE) { it.speed >= it.ride.idleSpeed }
            transition(SkateState.RIDE, SkateState.IDLE) { !it.pushHeld && it.speed < it.ride.idleSpeed }

            transition(SkateState.RIDE, SkateState.MANUAL, 8) { it.grounded && it.manualHeld && it.speed >= it.manual.minSpeed }
            transition(SkateState.MANUAL, SkateState.BAIL, 20) { abs(it.manualAngle) >= it.manual.bailAngleDeg }
            transition(SkateState.MANUAL, SkateState.RIDE, 5) { !it.manualHeld }

            transition(SkateState.THROW_DOWN, SkateState.RIDE, 10) {
                it.throwProgress >= 1f && it.speed >= it.ride.idleSpeed
            }
            transition(SkateState.THROW_DOWN, SkateState.IDLE) { it.throwProgress >= 1f }
            transition(SkateState.BAIL, SkateState.IDLE) { timeInState >= it.bail.recoverySec }
        }
    }

    private fun StateMachine<SkateState, SkateStateComponent>.push() {
        val asked = { c: SkateStateComponent -> c.pushHeld && SkateSurfaceResponse.canPush(c.responseSurface) }
        val goesOn = { c: SkateStateComponent ->
            val ends = c.brakeHeld || c.manualHeld || c.nearGrindable
            asked(c) || (c.stroke.unfinished && !ends && SkateSurfaceResponse.canPush(c.responseSurface))
        }
        onEnter(SkateState.PUSH) { it.stroke.begin(it.mongoAsked == true) }
        listOf(SkateState.IDLE, SkateState.RIDE).forEach { from ->
            transition(from, SkateState.PUSH) { asked(it) && it.speed < it.push.noGainSpeed }
        }
        transition(SkateState.PUSH, SkateState.RIDE) {
            it.speed >= it.push.noGainSpeed || (!goesOn(it) && it.speed >= it.ride.idleSpeed)
        }
        transition(SkateState.PUSH, SkateState.IDLE) { !goesOn(it) && it.speed < it.ride.idleSpeed }
    }

    private companion object {
        const val TRICK = "TRICK"

        /** Degrees between the board and his way: no wobble yet, and all of it. */
        const val STRAIGHT = 12f
        const val CROOKED = 35f

        /** 1/s. */
        const val SKID_RATE = 6f
        const val HALF = 0.5f

        /** Radians. */
        const val SQUARE = 0.03f

        /** Upward share of the impulse that drops off a grind. */
        const val DROP_OFF_LIFT = 0.7f

        /** Metres from his feet, with the board between, and seconds of his fall. */
        const val RAIL_REACH = 0.16f
        const val RAIL_SECONDS = 0.1f

        /** 1/s: onto the rail, along it, and the board square to it. */
        const val RAIL_PULL = 20f
        const val RAIL_TURN = 5f
        const val RAIL_SQUARE = 12f

        /** m/s. */
        const val MOST_PULL = 2.5f

        const val MOST_DAMPING = 0.9f

        /** m/s. */
        const val STILL = 1e-2f

        /** 1/s. */
        const val THROW_YAW_RATE = 12f

        /**
         * For a skater without a throw-down clip: the leap of the jump clip, in seconds, without the crouch before it,
         * which would bend the head into a first-person view.
         */
        const val STAND_IN_CLIP = "jump"
        const val HOP_FROM = 0.74f
        const val HOP_TO = 0.81f
    }
}
