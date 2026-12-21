package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.ecs.components.LocomotionComponent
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

    /** In the air it keeps the walk or run speed it asks for. */
    fun targetSpeed(state: LocomotionState, magnitude: Float, sprint: Boolean, c: LocomotionComponent, digital: Boolean = false): Float = when (state) {
        LocomotionState.RUN -> c.runSpeed
        LocomotionState.WALK -> c.walkSpeed
        LocomotionState.TAKEOFF, LocomotionState.AIR -> if (runs(magnitude, sprint, c, digital)) c.runSpeed else c.walkSpeed
        LocomotionState.IDLE -> 0f
    } * c.speedScale.coerceAtLeast(0f)

    fun acceleration(grounded: Boolean, c: LocomotionComponent): Float = c.acceleration * if (grounded) 1f else c.airControl

    /** Braking is stronger than the push, so a run starts fast and stops with weight but not instantly. */
    fun groundRate(speed: Float, target: Float, c: LocomotionComponent): Float =
        if (target < speed) c.deceleration else c.acceleration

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
        var c = LocomotionComponent()
    }

    private val context = Context()
    private val direction = Vector3f()
    private val air = Vector2f()
    private val machine = buildMachine()

    fun update(c: LocomotionComponent, input: CharacterInput, dt: Float): CharacterMotion {
        context.input = input
        context.c = c
        context.magnitude = LocomotionMath.moveMagnitude(input)
        c.airborneTime = LocomotionMath.airborneTime(c.airborneTime, input.grounded, dt)
        c.jumpBuffer = LocomotionMath.jumpBuffer(c.jumpBuffer, input.jumpPressed, dt, c)
        context.jumpRequested = input.jumpPressed || c.jumpBuffer > 0f

        machine.restore(c.state, c.stateTime, c.previousState)
        val changed = machine.update(context, dt)
        val current = machine.current
        c.state = current
        c.stateTime = machine.timeInState
        c.previousState = machine.previous
        if (changed && current == LocomotionState.TAKEOFF) c.jumpBuffer = 0f
        val verticalVelocity = verticalVelocity(c, input, changed, current)
        updateFall(c, input, changed, current)
        updatePosture(c, input, current, dt)
        landed(c, current, verticalVelocity, dt)?.let { return it }
        if (c.posture == Posture.SLIDE) return slide(c, input, current, verticalVelocity, dt)

        c.balancing = PostureMath.balances(input.grounded, c.posture, input.groundWidth, c.postureTuning)
        var target = LocomotionMath.targetSpeed(current, context.magnitude, input.sprint, c, input.digitalMove) * postureScale(c, input)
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
            if (c.speed > 0f && c.heading.lengthSquared() > 0f) velocity = Vector3f(c.heading).mul(c.speed)
        }

        // A first-person aim turns the body to the look at once, moving or not: it strafes.
        val aimed = !input.faceYaw.isNaN()
        val state = stateName(c, current, input)
        return CharacterMotion(
            state = state,
            horizontalVelocity = velocity,
            targetYaw = if (aimed) input.faceYaw else targetYaw,
            yawRate = c.rotationSpeed,
            snapYaw = aimed,
            animation = c.animations[state],
            verticalVelocity = verticalVelocity,
            crouch = c.posture != Posture.STAND,
        )
    }

    private fun updatePosture(c: LocomotionComponent, input: CharacterInput, current: LocomotionState, dt: Float) {
        val pressed = input.crouch && !c.crouchHeld
        c.crouchHeld = input.crouch
        val airborne = current == LocomotionState.TAKEOFF || current == LocomotionState.AIR
        val next = PostureMath.next(
            c.posture, c.postureTime, input.crouch, pressed, input.grounded, airborne, c.speed, input.overheadClearance, c.postureTuning,
        )
        if (next == c.posture) {
            c.postureTime += dt
            return
        }
        if (next == Posture.SLIDE) {
            c.speed = PostureMath.slideEntrySpeed(c.speed, c.postureTuning)
            if (c.heading.lengthSquared() < 1e-8f) MotionMath.directionOfYaw(input.yaw, c.heading)
        }
        c.posture = next
        c.postureTime = 0f
    }

    /** At touchdown after a fall from `rollMinHeight`: a roll when moving, else a hard landing. */
    private fun updateFall(c: LocomotionComponent, input: CharacterInput, changed: Boolean, current: LocomotionState) {
        if (current == LocomotionState.TAKEOFF || current == LocomotionState.AIR) {
            c.landing = Landing.NONE
            if (!input.grounded) c.fallSpeed = maxOf(c.fallSpeed, -input.verticalSpeed)
            return
        }
        if (changed && machine.previous == LocomotionState.AIR) {
            c.landing = LandingMath.on(c.fallSpeed, input.gravity, c.speed, c.landingTuning)
            c.landingTime = 0f
            if (input.horizontalVelocity.lengthSquared() > 1e-4f) c.heading.set(input.horizontalVelocity.x, 0f, input.horizontalVelocity.y).normalize()
            if (c.landing == Landing.ROLL) c.speed *= c.landingTuning.rollSpeedKeep.coerceIn(0f, 1f)
            if (c.landing == Landing.HARD) c.speed = 0f
        }
        c.fallSpeed = 0f
    }

    /** Null when no landing plays: a roll carries on straight, a hard landing holds still. */
    private fun landed(c: LocomotionComponent, current: LocomotionState, verticalVelocity: Float, dt: Float): CharacterMotion? {
        if (c.landing == Landing.NONE) return null
        if (c.landingTime >= LandingMath.duration(c.landing, c.landingTuning)) {
            c.landing = Landing.NONE
            return null
        }
        c.landingTime += dt
        val roll = c.landing == Landing.ROLL
        val key = if (roll) LandingMath.ROLL else LandingMath.HARD_LAND
        val state = key.takeIf { c.animations.containsKey(it) } ?: current.name
        return CharacterMotion(
            state = state,
            horizontalVelocity = if (roll) Vector3f(c.heading).mul(c.speed) else Vector3f(),
            targetYaw = if (roll && c.heading.lengthSquared() > 0f) MotionMath.yawOfDirection(c.heading) else Float.NaN,
            yawRate = c.rotationSpeed,
            animation = c.animations[state],
            verticalVelocity = verticalVelocity,
            crouch = roll,
        )
    }

    /** Standing up waits under a ceiling: until the body is up, it moves as crouched. */
    private fun bodyPosture(c: LocomotionComponent, input: CharacterInput): Posture =
        if (c.posture == Posture.STAND && input.crouched && input.grounded) Posture.CROUCH else c.posture

    private fun postureScale(c: LocomotionComponent, input: CharacterInput): Float = when (bodyPosture(c, input)) {
        Posture.CROUCH -> c.crouchSpeedScale.coerceIn(0f, 1f)
        Posture.CRAWL -> c.postureTuning.crawlSpeedScale.coerceIn(0f, 1f)
        Posture.STAND, Posture.SLIDE -> 1f
    }

    /** The posture's own name when the animation map has a clip for it, else the locomotion state's. */
    private fun stateName(c: LocomotionComponent, current: LocomotionState, input: CharacterInput? = null): String {
        val posture = if (input == null) c.posture else bodyPosture(c, input)
        return PostureMath.animationKey(posture, current != LocomotionState.IDLE, c.balancing)?.takeIf { c.animations.containsKey(it) } ?: current.name
    }

    /** Braking along the heading, which the stick bends only a little. */
    private fun slide(c: LocomotionComponent, input: CharacterInput, current: LocomotionState, verticalVelocity: Float, dt: Float): CharacterMotion {
        val t = c.postureTuning
        MotionMath.cameraRelativeDirection(input.cameraForward, input.cameraRight, input.move, direction)
        if (LocomotionMath.hasInput(context.magnitude, c)) PostureMath.steer(c.heading, direction, t.slideSteer * dt)
        c.speed = MotionMath.approach(c.speed, 0f, t.slideFriction * dt)
        val state = stateName(c, current)
        return CharacterMotion(
            state = state,
            horizontalVelocity = Vector3f(c.heading).mul(c.speed),
            targetYaw = MotionMath.yawOfDirection(c.heading),
            yawRate = c.rotationSpeed,
            animation = c.animations[state],
            verticalVelocity = verticalVelocity,
            crouch = true,
        )
    }

    private fun verticalVelocity(c: LocomotionComponent, input: CharacterInput, changed: Boolean, current: LocomotionState): Float {
        if (LocomotionMath.launches(changed, machine.previous, current)) {
            c.jumpRising = true
            return LocomotionMath.jumpSpeed(c.jumpHeight, input.gravity)
        }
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

    private fun StateMachine<LocomotionState, Context>.landed(x: Context) = timeInState >= x.c.minAirTime
}
