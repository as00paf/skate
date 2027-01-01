package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.gameplay.stats.BuiltInStats
import org.joml.Vector2f
import org.joml.Vector3f
import kotlin.math.sqrt

/** Pure on-foot rules, shared by [LocomotionStep] and its tests. */
object LocomotionMath {

    fun moveMagnitude(input: CharacterInput): Float = input.move.length().let { if (it.isNaN()) 0f else it }

    fun hasInput(magnitude: Float, c: LocomotionComponent) = magnitude > c.moveDeadZone

    /** Keys ([digital]) always reach full length, so only sprint runs. */
    fun wantsRun(magnitude: Float, sprint: Boolean, c: LocomotionComponent, digital: Boolean = false) =
        hasInput(magnitude, c) && runs(magnitude, sprint, c, digital)

    private fun runs(magnitude: Float, sprint: Boolean, c: LocomotionComponent, digital: Boolean) =
        sprint || (!digital && magnitude > c.runInputThreshold)

    /** Share of the walk speed a barely bent stick still gets: slower is a crawl the walk clip cannot show. */
    const val MIN_WALK_SHARE = 0.3f

    /** An analog stick walks in proportion to its bend (full speed at the run threshold); keys walk at full speed. */
    fun walkShare(magnitude: Float, c: LocomotionComponent, digital: Boolean): Float {
        if (digital) return 1f
        val full = c.runInputThreshold.coerceAtLeast(c.moveDeadZone + 0.01f)
        return (magnitude / full).coerceIn(MIN_WALK_SHARE, 1f)
    }

    /**
     * Playback rate of the clip of [state] that matches the [speed] the body really moves at (no foot sliding), never
     * below [MIN_WALK_SHARE] of the clip so a slow walk still plays. A [moveFactor] on the speed or a surface that
     * slows him widens the limits, so the feet keep up with them.
     */
    fun animationRate(state: LocomotionState, speed: Float, c: LocomotionComponent, moveFactor: Float = 1f): Float {
        val authored = when (state) {
            LocomotionState.WALK -> c.walkSpeed
            LocomotionState.RUN -> c.runSpeed
            else -> 0f
        }
        if (authored <= 0f) return 1f
        val factor = moveFactor * c.speedScale.coerceAtLeast(0f)
        return (speed / authored).coerceIn(MIN_WALK_SHARE * minOf(factor, 1f), MAX_RATE * maxOf(factor, 1f))
    }

    const val MAX_RATE = 1.5f

    /** In the air it keeps the walk or run speed it asks for. */
    fun targetSpeed(
        state: LocomotionState, magnitude: Float, sprint: Boolean, c: LocomotionComponent, digital: Boolean = false,
    ): Float = when (state) {
        LocomotionState.RUN -> c.runSpeed
        LocomotionState.WALK -> c.walkSpeed * walkShare(magnitude, c, digital)
        LocomotionState.TAKEOFF, LocomotionState.AIR -> if (runs(magnitude, sprint, c, digital)) c.runSpeed else c.walkSpeed
        LocomotionState.IDLE -> 0f
    } * c.speedScale.coerceAtLeast(0f)

    fun acceleration(grounded: Boolean, c: LocomotionComponent): Float = c.acceleration * if (grounded) 1f else c.airControl

    /** Braking is stronger than the push, so a run starts fast and stops with weight but not instantly. */
    fun groundRate(speed: Float, target: Float, c: LocomotionComponent): Float =
        if (target < speed) c.deceleration else c.acceleration

    /** What is left of a push that ended; null when there is nothing to stop, or friction does it. */
    fun brake(input: CharacterInput, maxDelta: Float): Vector3f? {
        val speed = input.horizontalVelocity.length()
        if (!input.frictionless || speed < MIN_COAST_SPEED) return null
        val left = MotionMath.approach(speed, 0f, maxDelta) / speed
        return Vector3f(input.horizontalVelocity.x * left, 0f, input.horizontalVelocity.y * left)
    }

    private const val MIN_COAST_SPEED = 1e-4f

    fun airborneTime(previous: Float, grounded: Boolean, dt: Float): Float = if (grounded) 0f else previous + dt

    fun jumpSpeed(height: Float, gravity: Float): Float = sqrt(2f * gravity.coerceAtLeast(0f) * height.coerceAtLeast(0f))

    fun launches(changed: Boolean, from: LocomotionState?, to: LocomotionState): Boolean =
        changed && from == LocomotionState.TAKEOFF && to == LocomotionState.AIR

    fun canJump(grounded: Boolean, airborneTime: Float, c: LocomotionComponent): Boolean = grounded || airborneTime <= c.coyoteTime

    fun jumpBuffer(previous: Float, pressed: Boolean, dt: Float, c: LocomotionComponent): Float =
        if (pressed) c.jumpBufferTime.coerceAtLeast(0f) else (previous - dt).coerceAtLeast(0f)

    /** The run-up's speed is kept: the stick bends the flight path by at most [maxDelta] m/s instead of snapping it. */
    fun airVelocity(velocity: Vector2f, direction: Vector3f, target: Float, maxDelta: Float, dest: Vector2f = Vector2f()): Vector2f {
        val speed = maxOf(target, velocity.length())
        val dx = direction.x * speed - velocity.x
        val dz = direction.z * speed - velocity.y
        val gap = sqrt(dx * dx + dz * dz)
        if (gap <= maxDelta || gap < 1e-6f) return dest.set(direction.x * speed, direction.z * speed)
        val k = maxDelta / gap
        return dest.set(velocity.x + dx * k, velocity.y + dz * k)
    }
}

/**
 * Generic on-foot controller. All state lives in the [LocomotionComponent]; the [StateMachine] is restored from it on
 * every [update], so nothing outlives a frame here.
 */
class LocomotionStep {

    private class Context {
        var input = CharacterInput()
        var magnitude = 0f
        var jumpRequested = false
        var moveFactor = 1f
        var c = LocomotionComponent()
    }

    private val context = Context()
    private val direction = Vector3f()
    private val air = Vector2f()
    private val machine = buildMachine()

    fun update(c: LocomotionComponent, input: CharacterInput, dt: Float): CharacterMotion {
        c.stepped = true
        context.input = input
        context.c = c
        context.magnitude = LocomotionMath.moveMagnitude(input)
        context.moveFactor = BuiltInStats.factor(c.gameObject, BuiltInStats.MOVE_SPEED) * input.moveScale
        c.airborneTime = LocomotionMath.airborneTime(c.airborneTime, input.grounded, dt)
        val jumpPressed = input.jumpPressed && !c.jumpUsed
        c.jumpUsed = false
        c.jumpBuffer = LocomotionMath.jumpBuffer(c.jumpBuffer, jumpPressed, dt, c)
        context.jumpRequested = jumpPressed || c.jumpBuffer > 0f

        machine.restore(c.state, c.stateTime, c.previousState)
        val changed = machine.update(context, dt)
        val current = machine.current
        c.state = current
        c.stateTime = machine.timeInState
        c.previousState = machine.previous
        if (changed && current == LocomotionState.TAKEOFF) c.jumpBuffer = 0f
        val verticalVelocity = verticalVelocity(c, input, changed, current)
        PushOff.advance(c, input, changed, current, dt)
        PostureSteps.updateFall(c, input, changed, current, machine.previous)
        PostureSteps.updatePosture(c, input, current, dt)
        val special = PostureSteps.landed(c, current, verticalVelocity, dt)
            ?: if (c.posture == Posture.SLIDE) PostureSteps.slide(c, input, current, verticalVelocity, dt) else null
        val motion = special ?: walk(c, input, current, verticalVelocity, dt)
        c.crouchAsked = motion.crouch
        return PushOff.shown(c, motion)
    }

    /** Something else moves the body this frame (a climb, a swim): the fall before it is over. */
    fun interrupt(c: LocomotionComponent) {
        if (c.state == LocomotionState.TAKEOFF) c.state = LocomotionState.AIR
        c.launched = false
        c.pushOffTime = Float.NaN
        c.fallSpeed = 0f
        c.landing = Landing.NONE
    }

    /** Put somewhere else: he stands still there, whatever he did before. */
    fun stop(c: LocomotionComponent) {
        interrupt(c)
        c.speed = 0f
        c.heading.zero()
        c.jumpBuffer = 0f
    }

    /** A hop off a beam, too short for a fall, does not end the balance. */
    private fun balances(c: LocomotionComponent, input: CharacterInput): Boolean {
        val hops = c.balancing && !input.grounded && c.posture == Posture.STAND
        return hops || PostureMath.balances(input.grounded, c.posture, input.groundWidth, c.postureTuning)
    }

    private fun walk(
        c: LocomotionComponent, input: CharacterInput, current: LocomotionState, verticalVelocity: Float, dt: Float,
    ): CharacterMotion {
        val onGround = current != LocomotionState.TAKEOFF && current != LocomotionState.AIR
        c.balancing = onGround && balances(c, input)
        val scale = PostureSteps.postureScale(c, input) * context.moveFactor
        var target = LocomotionMath.targetSpeed(current, context.magnitude, input.sprint, c, input.digitalMove) * scale
        if (c.balancing) target = minOf(target, c.postureTuning.balanceSpeed)
        val accel = LocomotionMath.acceleration(input.grounded, c)
        val controllable = LocomotionMath.hasInput(context.magnitude, c) && accel > 0f && current != LocomotionState.IDLE

        var velocity: Vector3f? = null
        var targetYaw = Float.NaN
        if (controllable) {
            MotionMath.cameraRelativeDirection(input.cameraForward, input.cameraRight, input.move, direction)
            if (direction.lengthSquared() > 0f) {
                if (input.grounded) {
                    c.speed = MotionMath.approach(c.speed, target, LocomotionMath.groundRate(c.speed, target, c) * dt)
                    velocity = Vector3f(direction).mul(c.speed)
                } else {
                    LocomotionMath.airVelocity(input.horizontalVelocity, direction, target, accel * dt, air)
                    c.speed = air.length()
                    velocity = Vector3f(air.x, 0f, air.y)
                }
                targetYaw = MotionMath.yawOfDirection(direction)
                c.heading.set(direction)
            }
        } else if (input.grounded) {
            c.speed = MotionMath.approach(c.speed, 0f, c.deceleration * dt)
            val walksOn = c.speed > 0f && c.heading.lengthSquared() > 0f
            velocity = if (walksOn) {
                Vector3f(c.heading).mul(c.speed)
            } else {
                LocomotionMath.brake(input, c.deceleration * dt)
            }
        }

        val aimed = !input.faceYaw.isNaN()
        val state = PostureSteps.stateName(c, current, input)
        return CharacterMotion(
            state = state,
            horizontalVelocity = velocity,
            targetYaw = if (aimed) input.faceYaw else targetYaw,
            yawRate = c.rotationSpeed,
            snapYaw = aimed,
            animation = c.animations[state],
            verticalVelocity = verticalVelocity,
            crouch = c.posture != Posture.STAND,
            animationRate = if (state == current.name) {
                LocomotionMath.animationRate(current, c.speed, c, context.moveFactor)
            } else {
                1f
            },
        )
    }

    private fun verticalVelocity(c: LocomotionComponent, input: CharacterInput, changed: Boolean, current: LocomotionState): Float {
        if (LocomotionMath.launches(changed, machine.previous, current)) {
            c.jumpRising = true
            c.launched = true
            val height = c.jumpHeight * BuiltInStats.factor(c.gameObject, BuiltInStats.JUMP_HEIGHT)
            return LocomotionMath.jumpSpeed(height, input.gravity)
        }
        if (current != LocomotionState.AIR) c.launched = false
        if (current != LocomotionState.AIR || input.verticalSpeed <= 0f) {
            c.jumpRising = false
            return Float.NaN
        }
        if (!c.jumpRising || input.jumpHeld) return Float.NaN
        c.jumpRising = false
        return input.verticalSpeed * c.jumpReleaseScale.coerceIn(0f, 1f)
    }

    fun respawn(c: LocomotionComponent) = c.reset()

    private fun buildMachine(): StateMachine<LocomotionState, Context> {
        val grounded = { x: Context -> x.input.grounded }
        val hasInput = { x: Context -> LocomotionMath.hasInput(x.magnitude, x.c) }
        val wantsRun = { x: Context -> LocomotionMath.wantsRun(x.magnitude, x.input.sprint, x.c, x.input.digitalMove) }
        val jumps = { x: Context -> x.jumpRequested && LocomotionMath.canJump(x.input.grounded, x.c.airborneTime, x.c) }
        val ground = listOf(LocomotionState.IDLE, LocomotionState.WALK, LocomotionState.RUN)

        return StateMachine<LocomotionState, Context>(LocomotionState.IDLE).apply {
            ground.forEach { from ->
                transition(from, LocomotionState.TAKEOFF, priority = 20) { jumps(it) }
                transition(from, LocomotionState.AIR, priority = 10) { !grounded(it) && it.c.airborneTime > it.c.coyoteTime }
            }
            transition(LocomotionState.IDLE, LocomotionState.RUN) { wantsRun(it) }
            transition(LocomotionState.IDLE, LocomotionState.WALK) { hasInput(it) }
            transition(LocomotionState.WALK, LocomotionState.RUN) { wantsRun(it) }
            transition(LocomotionState.WALK, LocomotionState.IDLE) { !hasInput(it) }
            transition(LocomotionState.RUN, LocomotionState.WALK) { hasInput(it) && !wantsRun(it) }
            transition(LocomotionState.RUN, LocomotionState.IDLE) { !hasInput(it) }
            transition(LocomotionState.TAKEOFF, LocomotionState.AIR) { timeInState >= it.c.takeOffTime }
            transition(LocomotionState.AIR, LocomotionState.IDLE) { grounded(it) && !hasInput(it) && landed(it) }
            transition(LocomotionState.AIR, LocomotionState.WALK) { grounded(it) && hasInput(it) && !wantsRun(it) && landed(it) }
            transition(LocomotionState.AIR, LocomotionState.RUN) { grounded(it) && wantsRun(it) && landed(it) }
        }
    }

    private fun StateMachine<LocomotionState, Context>.landed(x: Context) =
        !x.c.launched || timeInState >= x.c.minAirTime
}
