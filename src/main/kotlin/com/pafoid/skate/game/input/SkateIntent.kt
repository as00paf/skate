package com.pafoid.skate.game.input

import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.game.player.InputTuning
import com.pafoid.skate.game.player.TrickType
import org.joml.Vector2f

/** Read from the [SkateActions] rather than the character's sprint/crouch/jump. */
data class SkateIntent(
    val pushHeld: Boolean = false,
    val manualHeld: Boolean = false,
    val olliePressed: Boolean = false,
    /** A pop when grounded, an air trick when airborne. */
    val trick: TrickType? = null,
    /** The scheme's own (feet, triggers) or the character's move. */
    val move: Vector2f = Vector2f(),
) {
    companion object {
        val NONE = SkateIntent()

        /** Call it every frame, on foot too, so a key already held when the rider steps on is not taken for a new ollie. */
        fun read(input: CharacterInput, tuning: InputTuning, tricks: SkateTrickInput.Frame = SkateTrickInput.Frame()): SkateIntent {
            val actions = input.actions
            val move = tricks.move ?: input.move
            val stick = move.length().let { if (it.isNaN()) 0f else it }
            val stickPush = stick > tuning.moveDeadZone && move.y > tuning.pushStickThreshold
            return SkateIntent(
                pushHeld = actions.isDown(SkateActions.PUSH) || stickPush,
                manualHeld = actions.isDown(SkateActions.MANUAL),
                olliePressed = actions.wasPressed(SkateActions.OLLIE),
                trick = tricks.trick,
                move = Vector2f(move),
            )
        }
    }
}
