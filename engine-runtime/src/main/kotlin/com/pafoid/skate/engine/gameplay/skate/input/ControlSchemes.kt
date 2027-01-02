package com.pafoid.skate.engine.gameplay.skate.input
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionBinding.GamepadAxis
import com.pafoid.skate.engine.input.ActionBinding.GamepadButton
import com.pafoid.skate.engine.input.listeners.GamepadConstants as Pad

enum class TrickStyle {
    /** EA's Skate: pull the right stick back, then flick it (direction and path pick the trick). */
    FLICK_IT,
    /** Session / Skater XL: pop with the back foot (right stick down), flick with the front foot; scoop = shove-it. */
    FEET,
    /** THPS: ollie button; flip button + direction in the air. */
    BUTTONS,
}

/**
 * What the gamepad does on the board; the keyboard does not ride.
 * @param gestures string key of the stick move that does an action the scheme binds to no gamepad button
 * @param stickPushBrake the left stick forward pushes and back brakes (no push or brake button)
 * @param mirrorGoofy left and right on the trick stick swap for a goofy rider: a kickflip is flicked over the toes
 */
data class ControlScheme(
    val id: String,
    val style: TrickStyle,
    val bindings: Map<String, List<ActionBinding>>,
    val stickPushBrake: Boolean = false,
    val tricks: TrickInputSettings = TrickInputSettings(),
    val gestures: Map<String, String> = emptyMap(),
    val mirrorGoofy: Boolean = false,
)

object ControlSchemes {
    /** Stick up reads negative raw, so -1. */
    private val steerStick = mapOf(SkateActions.STEER to listOf(GamepadAxis(Pad.AXIS_LEFT_X)))

    private val leftStick = steerStick + mapOf(
        SkateActions.LEAN to listOf(GamepadAxis(Pad.AXIS_LEFT_Y, -1f)),
    )

    private val trickStick = mapOf(
        SkateActions.TRICK_X to listOf(GamepadAxis(Pad.AXIS_RIGHT_X)),
        SkateActions.TRICK_Y to listOf(GamepadAxis(Pad.AXIS_RIGHT_Y, -1f)),
    )

    private val pushBrake = mapOf(
        SkateActions.PUSH to listOf(GamepadButton(Pad.BUTTON_A)),
        SkateActions.BRAKE to listOf(GamepadButton(Pad.BUTTON_B)),
    )

    /** Which button pushes with which foot, as in the new skate. (Skate 2 and 3 have them the other way round). */
    private val pushFeet = mapOf(
        SkateActions.PUSH_LEFT to listOf(GamepadButton(Pad.BUTTON_A)),
        SkateActions.PUSH to listOf(GamepadButton(Pad.BUTTON_X)),
    )

    private val grabHands = mapOf(
        SkateActions.GRAB_LEFT to listOf(GamepadAxis(Pad.AXIS_LEFT_TRIGGER)),
        SkateActions.GRAB_RIGHT to listOf(GamepadAxis(Pad.AXIS_RIGHT_TRIGGER)),
    )

    /**
     * The scheme of the game, EA's Skate: the left stick steers, the right stick crouches, pops every trick, manuals
     * half pulled and balances; A and X push, B brakes and drops off a grind, a trigger grabs with the
     * hand of its side.
     */
    val FLICK_IT = ControlScheme(
        id = "flick_it", style = TrickStyle.FLICK_IT,
        bindings = pushBrake + pushFeet + trickStick + steerStick + grabHands,
        mirrorGoofy = true,
        tricks = TrickInputSettings(flick = FlickSettings(windowSec = 0.45f)),
        gestures = mapOf(
            SkateActions.OLLIE to "gesture.right_down_up",
            SkateActions.FLIP to "gesture.right_down_up_side",
            SkateActions.MANUAL to "gesture.right_half_down",
        ),
    )

    /** Not offered to the player. Left stick = front foot, right = back foot, the triggers turn; A pushes, B brakes. */
    val FEET = ControlScheme(
        id = "feet", style = TrickStyle.FEET,
        bindings = pushBrake + trickStick + mapOf(
            SkateActions.STEER to listOf(GamepadAxis(Pad.AXIS_LEFT_TRIGGER, -1f), GamepadAxis(Pad.AXIS_RIGHT_TRIGGER)),
            SkateActions.FRONT_X to listOf(GamepadAxis(Pad.AXIS_LEFT_X)),
            SkateActions.FRONT_Y to listOf(GamepadAxis(Pad.AXIS_LEFT_Y, -1f)),
            SkateActions.MANUAL to listOf(GamepadButton(Pad.BUTTON_LB)),
        ),
        tricks = TrickInputSettings(flick = FlickSettings(windowSec = 0.45f)),
        gestures = mapOf(
            SkateActions.OLLIE to "gesture.feet_up",
            SkateActions.FLIP to "gesture.feet_up_side",
        ),
    )

    /** Not offered to the player. A ollies on release, X + left stick flips in the air, left stick pushes. */
    val BUTTONS = ControlScheme(
        id = "buttons", style = TrickStyle.BUTTONS,
        bindings = leftStick + mapOf(
            SkateActions.OLLIE to listOf(GamepadButton(Pad.BUTTON_A)),
            SkateActions.FLIP to listOf(GamepadButton(Pad.BUTTON_X)),
            SkateActions.MANUAL to listOf(GamepadButton(Pad.BUTTON_LB)),
        ),
        stickPushBrake = true,
        gestures = mapOf(
            SkateActions.PUSH to "gesture.left_up",
            SkateActions.BRAKE to "gesture.left_down",
        ),
    )

    val all: List<ControlScheme> = listOf(FLICK_IT, FEET, BUTTONS)
    val DEFAULT = FLICK_IT

    /** The ids of the four schemes before the merge still resolve. */
    private val aliases = mapOf("ea_skate" to "flick_it", "session" to "feet", "skater_xl" to "feet", "thps" to "buttons")

    fun byId(id: String?): ControlScheme? {
        val resolved = aliases[id] ?: id
        return all.firstOrNull { it.id == resolved }
    }
}

/** The scheme of the riders that name none of their own; the game offers no choice. */
object SkateControls {
    @Volatile
    var scheme: ControlScheme = ControlSchemes.DEFAULT
        private set

    /** Unknown ids give the default; the skate actions are redefined on the next frame. */
    fun select(id: String?) {
        val next = ControlSchemes.byId(id) ?: ControlSchemes.DEFAULT
        if (next == scheme) return
        scheme = next
        ActionPresets.invalidate()
    }
}
