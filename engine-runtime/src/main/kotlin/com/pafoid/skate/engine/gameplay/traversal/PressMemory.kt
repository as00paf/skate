package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.LocomotionComponent

/** The jump and crouch presses a move had no use for. They work when it ends, unless that takes too long. */
class PressMemory {
    /** Seconds left. */
    var jump: Float = 0f
        private set

    /** Seconds left. */
    var crouch: Float = 0f
        private set

    private var crouchHeld = false

    /** Crouch went down in this frame. */
    var crouched = false
        private set

    /** A press counts for [keep] seconds. While [state] has its own use for the buttons, nothing is kept. */
    fun note(state: TraversalState, input: TraversalInput, keep: Float, dt: Float) {
        crouched = input.dropPressed && !crouchHeld
        crouchHeld = input.dropPressed
        if (state in HOLDS) {
            jump = 0f
            crouch = 0f
            return
        }
        jump = if (input.jumpPressed) keep else (jump - dt).coerceAtLeast(0f)
        crouch = if (crouched) keep else (crouch - dt).coerceAtLeast(0f)
    }

    /** The buttons as pressed during a grab, for the hang that follows it. */
    fun recall(input: TraversalInput): TraversalInput = input.copy(
        jumpPressed = input.jumpPressed || jump > 0f,
        dropPressed = input.dropPressed || crouch > 0f,
    )

    /** The move is over: on foot he still jumps or slides. */
    fun handTo(locomotion: LocomotionComponent) {
        locomotion.jumpBuffer = maxOf(locomotion.jumpBuffer, jump)
        locomotion.crouchBuffer = maxOf(locomotion.crouchBuffer, crouch)
        clear()
    }

    fun clear() {
        jump = 0f
        crouch = 0f
    }

    private companion object {
        val HOLDS = setOf(
            TraversalState.HANG, TraversalState.SHIMMY, TraversalState.POLE, TraversalState.BARS, TraversalState.SWING,
            TraversalState.WALL_RUN_SIDE, TraversalState.WALL_CLIMB, TraversalState.LADDER,
        )
    }
}
