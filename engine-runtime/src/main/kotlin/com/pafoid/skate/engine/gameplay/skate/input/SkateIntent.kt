package com.pafoid.skate.engine.gameplay.skate.input
import com.pafoid.skate.engine.gameplay.ActionQuery
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.skate.player.InputTuning
import com.pafoid.skate.engine.gameplay.skate.player.ManualType
import com.pafoid.skate.engine.gameplay.skate.player.TrickType
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import org.joml.Vector2f

/** The foot that pushes. */
enum class PushFoot {
    LEFT, RIGHT;

    /** With the front foot instead of the back one. */
    fun isMongo(stance: PreferredStance): Boolean = (this == LEFT) == (stance == PreferredStance.REGULAR)
}

/** Read from the [SkateActions] rather than the character's sprint/crouch/jump. */
data class SkateIntent(
    val pushHeld: Boolean = false,
    /** Null when not pushing, or pushed by the stick. */
    val pushFoot: PushFoot? = null,
    val brakeHeld: Boolean = false,
    /** The brake action alone, without a move pulled back (that leans into a 5-0): it keeps or drops off a rail. */
    val brakeAction: Boolean = false,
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
    /** A hand that holds, or wants to hold, the board. */
    val grabLeft: Boolean = false,
    val grabRight: Boolean = false,
    /** Where on the board: the trick stick, 1 toward the nose, -1 toward the tail. */
    val grabAim: Float = 0f,
    /** x steer (+ right), y lean (+ forward). */
    val move: Vector2f = Vector2f(),
) {
    companion object {
        val NONE = SkateIntent()

        /**
         * [generic] is the character's own move: it steers a rider driven without skate actions (AI, tests). [stickLean]
         * is the trick stick's ([SkateTrickInput.stickLean]).
         */
        fun rideMove(actions: ActionQuery, generic: Vector2f = Vector2f(), stickLean: Float = 0f): Vector2f {
            val lean = actions.value(SkateActions.LEAN) + actions.value(SkateActions.FRONT_Y) + stickLean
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
            val foot = when {
                actions.isDown(SkateActions.PUSH) -> PushFoot.RIGHT
                actions.isDown(SkateActions.PUSH_LEFT) -> PushFoot.LEFT
                else -> null
            }
            val brakeAction = actions.isDown(SkateActions.BRAKE)
            return SkateIntent(
                pushFoot = foot,
                pushHeld = foot != null || (stickActive && stick.y > tuning.pushStickThreshold),
                brakeHeld = brakeAction || (stickActive && stick.y < -tuning.pushStickThreshold),
                brakeAction = brakeAction,
                manualHeld = actions.isDown(SkateActions.MANUAL) || tricks.manual != null,
                manual = tricks.manual,
                olliePressed = tricks.ollie,
                popStrength = tricks.popStrength,
                trick = tricks.trick,
                airTrick = tricks.airTrick,
                grabLeft = actions.isDown(SkateActions.GRAB_LEFT),
                grabRight = actions.isDown(SkateActions.GRAB_RIGHT),
                grabAim = actions.value(SkateActions.TRICK_Y),
                move = Vector2f(move),
            )
        }
    }
}
