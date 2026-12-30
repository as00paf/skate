package com.pafoid.skate.engine.gameplay.skate.input
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionBinding.GamepadAxis
import com.pafoid.skate.engine.input.ActionBinding.GamepadButton
import com.pafoid.skate.engine.input.ActionBinding.Key
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.input.InputSchemeMode
import com.pafoid.skate.engine.input.InputSchemeTracker
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.ui.GameOption
import com.pafoid.skate.engine.input.listeners.GamepadConstants as Pad

enum class TrickStyle {
    /** EA Skate: pull the right stick back, then flick it (direction and path pick the trick). */
    FLICK_IT,
    /** Session / Skater XL: pop with the back foot (right stick down), flick with the front foot; scoop = shove-it. */
    FEET,
    /** THPS: ollie button; flip button + direction in the air. */
    BUTTONS,
}

/**
 * The keyboard plays the same in every scheme ([ControlSchemes.keyboard]); the schemes differ on the gamepad.
 * @param gestures string key of the stick move that does an action the scheme binds to no gamepad button
 * @param stickPushBrake the left stick forward pushes and back brakes (no push or brake button on the gamepad)
 */
data class ControlScheme(
    val id: String,
    /** E.g. "Controls: Flick-it". */
    val labelKey: String,
    val style: TrickStyle,
    val bindings: Map<String, List<ActionBinding>>,
    val stickPushBrake: Boolean = false,
    val tricks: TrickInputSettings = TrickInputSettings(),
    val gestures: Map<String, String> = emptyMap(),
)

object ControlSchemes {
    val keyboard: Map<String, List<ActionBinding>> = mapOf(
        SkateActions.PUSH to listOf(Key(Keys.W)),
        SkateActions.BRAKE to listOf(Key(Keys.S)),
        SkateActions.STEER to listOf(Key(Keys.A, -1f), Key(Keys.D)),
        SkateActions.OLLIE to listOf(Key(Keys.SPACE)),
        SkateActions.FLIP to listOf(Key('J'.code)),
        SkateActions.MANUAL to listOf(Key(Keys.LEFT_CONTROL)),
    )

    /** Stick up reads negative raw, so -1. */
    private val leftStick = mapOf(
        SkateActions.STEER to listOf(GamepadAxis(Pad.AXIS_LEFT_X)),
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

    /** Keyboard bindings first, then the gamepad's. */
    private fun withKeyboard(pad: Map<String, List<ActionBinding>>): Map<String, List<ActionBinding>> =
        (keyboard.keys + pad.keys).associateWith { keyboard[it].orEmpty() + pad[it].orEmpty() }

    /** Left stick steers and leans, right stick pops every trick, half pulled it manuals; A pushes, B brakes. */
    val FLICK_IT = ControlScheme(
        id = "flick_it", labelKey = "controls.flick_it", style = TrickStyle.FLICK_IT,
        bindings = withKeyboard(pushBrake + leftStick + trickStick),
        tricks = TrickInputSettings(flick = FlickSettings(windowSec = 0.45f)),
        gestures = mapOf(
            SkateActions.OLLIE to "gesture.right_down_up",
            SkateActions.FLIP to "gesture.right_down_up_side",
            SkateActions.MANUAL to "gesture.right_half_down",
        ),
    )

    /** Left stick = front foot, right = back foot, the triggers turn; A pushes, B brakes. */
    val FEET = ControlScheme(
        id = "feet", labelKey = "controls.feet", style = TrickStyle.FEET,
        bindings = withKeyboard(
            pushBrake + trickStick + mapOf(
                SkateActions.STEER to listOf(GamepadAxis(Pad.AXIS_LEFT_TRIGGER, -1f), GamepadAxis(Pad.AXIS_RIGHT_TRIGGER)),
                SkateActions.FRONT_X to listOf(GamepadAxis(Pad.AXIS_LEFT_X)),
                SkateActions.FRONT_Y to listOf(GamepadAxis(Pad.AXIS_LEFT_Y, -1f)),
                SkateActions.MANUAL to listOf(GamepadButton(Pad.BUTTON_LB)),
            ),
        ),
        tricks = TrickInputSettings(flick = FlickSettings(windowSec = 0.45f)),
        gestures = mapOf(
            SkateActions.OLLIE to "gesture.feet_up",
            SkateActions.FLIP to "gesture.feet_up_side",
        ),
    )

    /** A ollies on release, X + left stick flips in the air; the left stick pushes and brakes. */
    val BUTTONS = ControlScheme(
        id = "buttons", labelKey = "controls.buttons", style = TrickStyle.BUTTONS,
        bindings = withKeyboard(
            leftStick + mapOf(
                SkateActions.OLLIE to listOf(GamepadButton(Pad.BUTTON_A)),
                SkateActions.FLIP to listOf(GamepadButton(Pad.BUTTON_X)),
                SkateActions.MANUAL to listOf(GamepadButton(Pad.BUTTON_LB)),
            ),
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

/** Chosen and saved through the pause menu, which shows both options only over a scene with a skater. */
object SkateControls {
    @Volatile
    var scheme: ControlScheme = ControlSchemes.DEFAULT
        private set

    const val OPTION_ID = "skate.controls"

    /** Each click picks the next scheme and saves it. */
    fun option(): GameOption = GameOption(
        id = OPTION_ID,
        values = ControlSchemes.all.map { it.id },
        default = ControlSchemes.DEFAULT.id,
        labelKey = { id -> (ControlSchemes.byId(id) ?: ControlSchemes.DEFAULT).labelKey },
        apply = ::select,
    ).also { it.shownIn = ::hasSkater }

    const val DEVICE_OPTION_ID = "skate.inputDevice"

    /** The template reads the keyboard or the gamepad, never both. Auto follows the last used device. */
    fun deviceOption(tracker: InputSchemeTracker): GameOption = GameOption(
        id = DEVICE_OPTION_ID,
        values = InputSchemeMode.entries.map { it.id },
        default = InputSchemeMode.AUTO.id,
        labelKey = { id ->
            val mode = InputSchemeMode.byId(id)
            if (mode != InputSchemeMode.AUTO) "input.${mode.id}"
            else if (tracker.active == InputScheme.GAMEPAD) "input.auto.gamepad" else "input.auto.keyboard"
        },
        apply = { tracker.mode = InputSchemeMode.byId(it) },
    ).also { it.shownIn = ::hasSkater }

    /** True when an object of [scene] has a [SkateStateComponent]: a game without skating gets no skate options. */
    fun hasSkater(scene: Scene): Boolean = hasSkaterIn(scene)

    private fun hasSkaterIn(node: GameObject): Boolean =
        node.getComponent<SkateStateComponent>() != null || node.children.any(::hasSkaterIn)

    /** Unknown ids give the default; the skate actions are redefined on the next frame. */
    fun select(id: String?) {
        val next = ControlSchemes.byId(id) ?: ControlSchemes.DEFAULT
        if (next == scheme) return
        scheme = next
        ActionPresets.invalidate()
    }
}
