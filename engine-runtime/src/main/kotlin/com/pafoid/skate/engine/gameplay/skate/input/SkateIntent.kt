package com.pafoid.skate.engine.gameplay.skate.input
import com.pafoid.skate.engine.gameplay.ActionQuery
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.skate.player.InputTuning
import com.pafoid.skate.engine.gameplay.skate.player.ManualType
import com.pafoid.skate.engine.gameplay.skate.player.TrickType
import org.joml.Vector2f

/** Read from the [SkateActions] rather than the character's sprint/crouch/jump. */
data class SkateIntent(
    val pushHeld: Boolean = false,
    val brakeHeld: Boolean = false,
    val manualHeld: Boolean = false,
    /** Asked by the trick stick; null lets the lean pick. */
    val manual: ManualType? = null,
    val olliePressed: Boolean = false,
    /** Share of the full ollie impulse. */
    val popStrength: Float = 1f,
    /** A pop when grounded, an air trick when airborne. */
    val trick: TrickType? = null,
    /** Only in the air. */
    val airTrick: TrickType? = null,
    /** x steer (+ right), y lean (+ forward). */
    val move: Vector2f = Vector2f(),
) {
    companion object {
        val NONE = SkateIntent()

        /**
         * The keyboard has no lean action: W (push) leans forward and S (brake) back. [generic] is the character's own
         * move, which riding consumes from the player; it still steers a rider driven without skate actions (AI, tests).
         */
        fun rideMove(actions: ActionQuery, keyboard: Boolean, generic: Vector2f = Vector2f()): Vector2f {
            val lean = if (keyboard) {
                (if (actions.isDown(SkateActions.PUSH)) 1f else 0f) - (if (actions.isDown(SkateActions.BRAKE)) 1f else 0f)
            } else actions.value(SkateActions.LEAN) + actions.value(SkateActions.FRONT_Y)
            return Vector2f(
                (actions.value(SkateActions.STEER) + generic.x).coerceIn(-1f, 1f),
                (lean + generic.y).coerceIn(-1f, 1f),
            )
        }

        /**
         * Call it every frame, on foot too, so a key already held when the rider steps on is not taken for a new ollie.
         * The character's own move pushes and brakes like the Buttons stick.
         */
        fun read(
            input: CharacterInput,
            tuning: InputTuning,
            scheme: ControlScheme,
            move: Vector2f,
            tricks: SkateTrickInput.Frame = SkateTrickInput.Frame(),
        ): SkateIntent {
            val actions = input.actions
            val stick = if (scheme.stickPushBrake && !input.digitalMove) move else input.move
            val length = stick.length().let { if (it.isNaN()) 0f else it }
            val stickActive = length > tuning.moveDeadZone
            return SkateIntent(
                pushHeld = actions.isDown(SkateActions.PUSH) || (stickActive && stick.y > tuning.pushStickThreshold),
                brakeHeld = actions.isDown(SkateActions.BRAKE) || (stickActive && stick.y < -tuning.pushStickThreshold),
                manualHeld = actions.isDown(SkateActions.MANUAL) || tricks.manual != null,
                manual = tricks.manual,
                olliePressed = tricks.ollie,
                popStrength = if (tricks.ollie) tricks.popStrength else 1f,
                trick = tricks.trick,
                airTrick = tricks.airTrick,
                move = Vector2f(move),
            )
        }
    }
}
