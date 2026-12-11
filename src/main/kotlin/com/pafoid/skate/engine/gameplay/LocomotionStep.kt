package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import org.joml.Vector2f
import org.joml.Vector3f
import kotlin.math.sqrt

/** Pure on-foot rules (GPL-40c), shared by [LocomotionStep] and its tests. No ECS, window or GL. */
object LocomotionMath {

    fun moveMagnitude(input: CharacterInput): Float = input.move.length().let { if (it.isNaN()) 0f else it }

    fun hasInput(magnitude: Float, c: LocomotionComponent) = magnitude > c.moveDeadZone

    /** Run on sprint, or with a stick pushed past the run threshold; keys ([digital]) always reach full length, so only sprint runs. */
    fun wantsRun(magnitude: Float, sprint: Boolean, c: LocomotionComponent, digital: Boolean = false) =
        hasInput(magnitude, c) && runs(magnitude, sprint, c, digital)

    private fun runs(magnitude: Float, sprint: Boolean, c: LocomotionComponent, digital: Boolean) =
        sprint || (!digital && magnitude > c.runInputThreshold)

    /**
     * Speed the character accelerates toward in [state], scaled by [LocomotionComponent.speedScale] (and by
     * [LocomotionComponent.crouchSpeedScale] when [crouched]); in the air it keeps the walk or run speed it asks for.
     */
    fun targetSpeed(
        state: LocomotionState, magnitude: Float, sprint: Boolean, c: LocomotionComponent, digital: Boolean = false, crouched: Boolean = false,
    ): Float = when (state) {
        LocomotionState.RUN -> c.runSpeed
        LocomotionState.WALK -> c.walkSpeed
        LocomotionState.TAKEOFF, LocomotionState.AIR -> if (runs(magnitude, sprint, c, digital)) c.runSpeed else c.walkSpeed
        LocomotionState.IDLE -> 0f
    } * c.speedScale.coerceAtLeast(0f) * (if (crouched) c.crouchSpeedScale.coerceIn(0f, 1f) else 1f)

    /** Ground acceleration, scaled by air control while airborne. */
    fun acceleration(grounded: Boolean, c: LocomotionComponent): Float = c.acceleration * if (grounded) 1f else c.airControl

    /** Seconds airborne after this frame. */
    fun airborneTime(previous: Float, grounded: Boolean, dt: Float): Float = if (grounded) 0f else previous + dt

    /** Upward speed that rises [height] metres against [gravity] (m/s²). */
    fun jumpSpeed(height: Float, gravity: Float): Float = sqrt(2f * gravity.coerceAtLeast(0f) * height.coerceAtLeast(0f))

    /** The jump leaves the ground exactly when the wind-up ends. */
    fun launches(changed: Boolean, from: LocomotionState?, to: LocomotionState): Boolean =
        changed && from == LocomotionState.TAKEOFF && to == LocomotionState.AIR

    /** On the ground, or off an edge for no longer than the coyote time. */
    fun canJump(grounded: Boolean, airborneTime: Float, c: LocomotionComponent): Boolean = grounded || airborneTime <= c.coyoteTime

    /** The press buffer after this frame: refilled by a press, else counting down. */
    fun jumpBuffer(previous: Float, pressed: Boolean, dt: Float, c: LocomotionComponent): Float =
        if (pressed) c.jumpBufferTime.coerceAtLeast(0f) else (previous - dt).coerceAtLeast(0f)

    /**
     * Airborne steering: [velocity] (x, z) eased toward [direction] at the larger of [target] and its own speed, by at
     * most [maxDelta] m/s. The run-up's momentum is kept; the stick bends the flight path instead of snapping it.
     */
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
 * Generic on-foot controller (replaces `LocomotionBehavior`, GPL-40c): reads the tuning of a [LocomotionComponent]
 * and keeps its state there, so nothing outlives a frame here. The [StateMachine] is restored from the component on
 * every [update]. One instance per caller (main thread only).
 *
 * The jump (GPL-80): a press is buffered for `jumpBufferTime`, so one made just before landing still jumps; it takes
 * off on the ground or within `coyoteTime` of walking off an edge; after `takeOffTime` the body leaves at the speed
 * that reaches `jumpHeight`, and releasing the button while rising keeps `jumpReleaseScale` of the rising speed. In the
 * air the stick bends the flight path (`airControl`) without losing the run-up's speed.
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

    /** Advances [c] by [dt] from [input] and returns the motion to apply. */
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

        val target = LocomotionMath.targetSpeed(current, context.magnitude, input.sprint, c, input.digitalMove, input.crouched)
        val accel = LocomotionMath.acceleration(input.grounded, c)
        val controllable = LocomotionMath.hasInput(context.magnitude, c) && accel > 0f && current != LocomotionState.IDLE

        var velocity: Vector3f? = null
        var targetYaw = Float.NaN
        if (controllable) {
            MotionMath.cameraRelativeDirection(input.cameraForward, input.cameraRight, input.move, direction)
            if (direction.lengthSquared() > 0f) {
                if (input.grounded) {
                    c.speed = MotionMath.approach(c.speed, target, accel * dt)
                    velocity = Vector3f(direction).mul(c.speed)
                } else {
                    LocomotionMath.airVelocity(input.horizontalVelocity, direction, target, accel * dt, air)
                    c.speed = air.length()
                    velocity = Vector3f(air.x, 0f, air.y)
                }
                targetYaw = MotionMath.yawOfDirection(direction)
            }
        } else if (input.grounded) {
            c.speed = 0f
        }

        // A first-person aim (GPL-73) turns the body to the look at once, moving or not: it strafes.
        val aimed = !input.faceYaw.isNaN()
        return CharacterMotion(
            state = current.name,
            horizontalVelocity = velocity,
            targetYaw = if (aimed) input.faceYaw else targetYaw,
            yawRate = c.rotationSpeed,
            snapYaw = aimed,
            animation = c.animations[current.name],
            verticalVelocity = verticalVelocity,
        )
    }

    /** The take-off speed on the frame the jump leaves; a cut while rising when jump is let go; else NaN. */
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

    /** Standing still in IDLE at the respawn point (GPL-32). */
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
