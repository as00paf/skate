package com.pafoid.skate.engine.gameplay.skate.player

import com.pafoid.skate.engine.animation.ClipMark
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.ThrowTiming

/** The ways onto the board and off it; holds no state of its own. */
internal class OnAndOff(
    private val skate: SkateStateComponent,
    private val rider: MountRiderComponent,
    private val locomotion: LocomotionComponent,
) {
    /** True: the board is in the hand and is thrown down first; `MountSystem` flies it to the feet. */
    fun getOn(input: CharacterInput, marks: (String) -> List<ClipMark>): Boolean {
        stop()
        if (!rider.carried) return false
        val timing = ThrowTiming.of(skate.animations[SkateState.THROW_DOWN.name]?.let(marks).orEmpty())
        rider.throwTiming = timing
        skate.throwProgress = 0f
        skate.throwSpeed = input.horizontalSpeed
        skate.throwStep = 0f
        skate.throwClipTime = if (timing == null) Float.NaN else 0f
        rider.raised = if (timing == null) 1f else 0f
        return true
    }

    /** A clip with its own timing has him step after the board when he stands; who runs is carried there. */
    fun followThrow() {
        val flight = rider.flight
        skate.throwProgress = if (flight.thrown) flight.progress else 1f
        val timing = rider.throwTiming ?: return
        rider.raised = flight.fallen
        skate.throwClipTime = skate.throwProgress * timing.seconds
        skate.throwStep = flight.closing * (1f - skate.throwSpeed / WALKS).coerceAtLeast(0f)
    }

    /** From a board that rolls or stands, with the clip for it, he steps off; else he is off at once. */
    fun getOff(input: CharacterInput) {
        val rolling = input.grounded && skate.state in STEPS_OFF
        if (rider.mounted && rolling && StepOff.NAME in skate.animations) {
            skate.stepOff.start(input, skate.preferredStance, skate.facing.backward > HALF)
        }
    }

    /** Null once he walks, or jumps out of it. */
    fun step(input: CharacterInput, dt: Float): CharacterMotion? {
        val off = skate.stepOff
        if (!off.active) return null
        val motion = skate.animations[StepOff.NAME]?.let(off::motion)
        if (motion == null || input.jumpPressed || !input.grounded) off.stop() else off.advance(dt)
        rider.steppingOff = off.active
        rider.raised = 1f - off.lowered
        if (!off.active) walkOn(input)
        return motion.takeIf { off.active }
    }

    private fun walkOn(input: CharacterInput) {
        rider.raised = 1f
        locomotion.speed = input.horizontalSpeed
        if (input.velocityYaw.isFinite()) locomotion.heading.set(MotionMath.directionOfYaw(input.velocityYaw))
    }

    fun stop() {
        skate.stepOff.stop()
        rider.steppingOff = false
        rider.raised = 1f
    }

    private companion object {
        val STEPS_OFF = setOf(SkateState.IDLE, SkateState.PUSH, SkateState.RIDE, SkateState.MANUAL)

        /** m/s from which the throw itself carries him to the board. */
        const val WALKS = 2.5f
        const val HALF = 0.5f
    }
}
