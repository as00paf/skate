package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import org.joml.Vector3f

/** The posture and landing half of [LocomotionStep]: crouch, slide, crawl, roll and hard landing. */
internal object PostureSteps {

    private val direction = Vector3f()

    fun updatePosture(c: LocomotionComponent, input: CharacterInput, current: LocomotionState, dt: Float) {
        val pressed = input.crouch && !c.crouchHeld
        c.crouchHeld = input.crouch
        val airborne = current == LocomotionState.TAKEOFF || current == LocomotionState.AIR || !input.grounded
        val early = c.crouchBuffer > 0f
        c.crouchBuffer = when {
            !airborne -> 0f
            pressed -> maxOf(c.crouchBuffer, c.postureTuning.slideBufferTime)
            else -> (c.crouchBuffer - dt).coerceAtLeast(0f)
        }
        val next = PostureMath.next(c, input, pressed || early, airborne)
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
    fun updateFall(
        c: LocomotionComponent,
        input: CharacterInput,
        changed: Boolean,
        current: LocomotionState,
        previous: LocomotionState?,
    ) {
        if (current == LocomotionState.TAKEOFF || current == LocomotionState.AIR) {
            c.landing = Landing.NONE
            if (!input.grounded) c.fallSpeed = maxOf(c.fallSpeed, -input.verticalSpeed)
            return
        }
        if (changed && previous == LocomotionState.AIR) {
            c.landing = LandingMath.on(c.fallSpeed, input.gravity, c.speed, c.landingTuning)
            c.landingTime = 0f
            val moving = input.horizontalVelocity
            if (moving.lengthSquared() > 1e-4f) c.heading.set(moving.x, 0f, moving.y).normalize()
            if (c.landing == Landing.ROLL) c.speed *= c.landingTuning.rollSpeedKeep.coerceIn(0f, 1f)
            if (c.landing == Landing.HARD) c.speed = 0f
        }
        c.fallSpeed = 0f
    }

    /** Null when no landing plays: a roll carries on straight, a hard landing holds still. */
    fun landed(c: LocomotionComponent, current: LocomotionState, verticalVelocity: Float, dt: Float): CharacterMotion? {
        if (c.landing != Landing.NONE && c.landingTime >= LandingMath.duration(c.landing, c.landingTuning)) {
            c.landing = Landing.NONE
        }
        if (c.landing == Landing.NONE) return null
        c.landingTime += dt
        val roll = c.landing == Landing.ROLL
        val key = if (roll) LandingMath.ROLL else LandingMath.HARD_LAND
        val state = key.takeIf { c.animations.containsKey(it) } ?: current.name
        val turns = roll && c.heading.lengthSquared() > 0f
        return CharacterMotion(
            state = state,
            horizontalVelocity = if (roll) Vector3f(c.heading).mul(c.speed) else Vector3f(),
            targetYaw = if (turns) MotionMath.yawOfDirection(c.heading) else Float.NaN,
            yawRate = c.rotationSpeed,
            animation = c.animations[state],
            verticalVelocity = verticalVelocity,
            crouch = roll,
        )
    }

    /** Standing up waits under a ceiling: until the body is up, it moves as crouched. */
    private fun bodyPosture(c: LocomotionComponent, input: CharacterInput): Posture =
        if (c.posture == Posture.STAND && input.crouched && input.grounded) Posture.CROUCH else c.posture

    /** In the open the body is up one frame after it was asked: that frame shows no crouch. */
    private fun shownPosture(c: LocomotionComponent, input: CharacterInput): Posture {
        val risesNow = c.crouchAsked && input.overheadClearance.isNaN()
        return if (risesNow) c.posture else bodyPosture(c, input)
    }

    fun postureScale(c: LocomotionComponent, input: CharacterInput): Float = when (bodyPosture(c, input)) {
        Posture.CROUCH -> c.crouchSpeedScale.coerceIn(0f, 1f)
        Posture.CRAWL -> c.postureTuning.crawlSpeedScale.coerceIn(0f, 1f)
        Posture.STAND, Posture.SLIDE -> 1f
    }

    /** The posture's own name when the animation map has a clip for it, else the locomotion state's. */
    fun stateName(c: LocomotionComponent, current: LocomotionState, input: CharacterInput? = null): String {
        val posture = if (input == null) c.posture else shownPosture(c, input)
        val key = PostureMath.animationKey(posture, current != LocomotionState.IDLE, c.balancing)
        return key?.takeIf { c.animations.containsKey(it) } ?: current.name
    }

    /** Braking along the heading, which the stick bends only a little. */
    fun slide(
        c: LocomotionComponent, input: CharacterInput, current: LocomotionState, verticalVelocity: Float, dt: Float,
    ): CharacterMotion {
        val t = c.postureTuning
        MotionMath.cameraRelativeDirection(input.cameraForward, input.cameraRight, input.move, direction)
        if (LocomotionMath.hasInput(LocomotionMath.moveMagnitude(input), c)) {
            PostureMath.steer(c.heading, direction, t.slideSteer * dt)
        }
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
            eitherFoot = true,
        )
    }
}
