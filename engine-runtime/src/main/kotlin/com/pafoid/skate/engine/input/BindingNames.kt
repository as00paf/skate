package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import kotlin.math.sign

/**
 * Translatable name of an [ActionBinding]: a key in the game string tables (`assets/Data/strings/game/bindings.properties`
 * and its translations) plus an English [fallback] for when the tables are not loaded. Sources the table does not
 * know (an unusual key code, mouse button or axis) use a `*.unknown` key formatted with [arg].
 */
data class BindingName(val key: String, val arg: Int? = null, val fallback: String) {
    /** [lookup] returns the table's text for a key, or null when the key is missing. */
    fun resolve(lookup: (String) -> String?): String {
        val text = lookup(key) ?: return fallback
        return if (arg == null) text else runCatching { String.format(text, arg) }.getOrDefault(fallback)
    }

    fun resolve(strings: StringManager): String = resolve { if (strings.hasString(it)) strings.getString(it) else null }
}

/**
 * Player-facing names of keys, mouse buttons and gamepad buttons and axes, for text such as "Press Esc" / "Press Start".
 * Gamepad names follow the face labels of the engine's Xbox-style layout ([GamepadConstants]): A/B/X/Y, LB/RB, LT/RT,
 * Back/Start. Key names are those of the US layout GLFW key codes stand for.
 */
object BindingNames {
    const val PREFIX = "binding."

    /** The game string table that holds every name; the editor reads it too, in its own language. */
    const val TABLE = "bindings.properties"

    private val KEY_TOKENS: Map<Int, String> = buildMap {
        put(32, "space"); put(39, "apostrophe"); put(44, "comma"); put(45, "minus"); put(46, "period"); put(47, "slash")
        for (d in 0..9) put(48 + d, "$d")
        put(59, "semicolon"); put(61, "equal")
        for (c in 'A'..'Z') put(c.code, c.lowercase())
        put(91, "left_bracket"); put(92, "backslash"); put(93, "right_bracket"); put(96, "grave_accent")
        put(256, "escape"); put(257, "enter"); put(258, "tab"); put(259, "backspace"); put(260, "insert"); put(261, "delete")
        put(262, "right"); put(263, "left"); put(264, "down"); put(265, "up")
        put(266, "page_up"); put(267, "page_down"); put(268, "home"); put(269, "end")
        put(280, "caps_lock"); put(281, "scroll_lock"); put(282, "num_lock"); put(283, "print_screen"); put(284, "pause")
        for (f in 1..25) put(289 + f, "f$f")
        for (d in 0..9) put(320 + d, "kp_$d")
        put(330, "kp_decimal"); put(331, "kp_divide"); put(332, "kp_multiply"); put(333, "kp_subtract"); put(334, "kp_add")
        put(335, "kp_enter"); put(336, "kp_equal")
        put(340, "left_shift"); put(341, "left_control"); put(342, "left_alt"); put(343, "left_super")
        put(344, "right_shift"); put(345, "right_control"); put(346, "right_alt"); put(347, "right_super"); put(348, "menu")
    }

    private val MOUSE_TOKENS = listOf("left", "right", "middle", "button4", "button5", "button6", "button7", "button8")

    private val PAD_TOKENS: Map<Int, String> = mapOf(
        GamepadConstants.BUTTON_A to "a", GamepadConstants.BUTTON_B to "b",
        GamepadConstants.BUTTON_X to "x", GamepadConstants.BUTTON_Y to "y",
        GamepadConstants.BUTTON_LB to "lb", GamepadConstants.BUTTON_RB to "rb",
        GamepadConstants.BUTTON_BACK to "back", GamepadConstants.BUTTON_START to "start",
        GamepadConstants.BUTTON_LS to "ls", GamepadConstants.BUTTON_RS to "rs",
        GamepadConstants.BUTTON_DPAD_UP to "dpad_up", GamepadConstants.BUTTON_DPAD_RIGHT to "dpad_right",
        GamepadConstants.BUTTON_DPAD_DOWN to "dpad_down", GamepadConstants.BUTTON_DPAD_LEFT to "dpad_left",
        GamepadConstants.BUTTON_GUIDE to "guide",
    )

    private val AXIS_TOKENS: Map<Int, String> = mapOf(
        GamepadConstants.AXIS_LEFT_X to "left_x", GamepadConstants.AXIS_LEFT_Y to "left_y",
        GamepadConstants.AXIS_RIGHT_X to "right_x", GamepadConstants.AXIS_RIGHT_Y to "right_y",
        GamepadConstants.AXIS_LEFT_TRIGGER to "lt", GamepadConstants.AXIS_RIGHT_TRIGGER to "rt",
    )

    /** Triggers read one way only, so they have no directional name. */
    private val TRIGGERS = setOf(GamepadConstants.AXIS_LEFT_TRIGGER, GamepadConstants.AXIS_RIGHT_TRIGGER)

    /** Every key code with a name of its own (the others use `binding.key.unknown`). */
    val namedKeys: Set<Int> get() = KEY_TOKENS.keys

    /**
     * Name of [binding]. A stick axis is named as a whole ("Left Stick") unless [directional]: then it is the direction
     * in which the binding reads a positive value ("Left Stick Up" for `GamepadAxis(AXIS_LEFT_Y, -1f)`, since GLFW's
     * Y axes point down).
     */
    fun of(binding: ActionBinding, directional: Boolean = false): BindingName = when (binding) {
        is ActionBinding.Key -> named("key", KEY_TOKENS[binding.key], binding.key, "Key %d")
        is ActionBinding.MouseButton -> named("mouse", MOUSE_TOKENS.getOrNull(binding.button), binding.button + 1, "Mouse %d")
        is ActionBinding.GamepadButton -> named("pad", PAD_TOKENS[binding.button], binding.button, "Button %d")
        is ActionBinding.GamepadAxis -> {
            val token = AXIS_TOKENS[binding.axis]
            val suffix = if (directional && token != null && binding.axis !in TRIGGERS) {
                if (sign(binding.scale) < 0f) ".neg" else ".pos"
            } else ""
            named("axis", token?.plus(suffix), binding.axis, "Axis %d")
        }
    }

    /** [of] resolved in [strings] (the game strings, `Engine.gameStrings`), in its current locale. */
    fun text(binding: ActionBinding, strings: StringManager, directional: Boolean = false): String =
        of(binding, directional).resolve(strings)

    /** Every key the table defines, for completeness checks of the string tables. */
    fun allKeys(): Set<String> = buildSet {
        KEY_TOKENS.values.forEach { add("${PREFIX}key.$it") }
        MOUSE_TOKENS.forEach { add("${PREFIX}mouse.$it") }
        PAD_TOKENS.values.forEach { add("${PREFIX}pad.$it") }
        AXIS_TOKENS.forEach { (axis, token) ->
            add("${PREFIX}axis.$token")
            if (axis !in TRIGGERS) { add("${PREFIX}axis.$token.pos"); add("${PREFIX}axis.$token.neg") }
        }
        listOf("key", "mouse", "pad", "axis").forEach { add("$PREFIX$it.unknown") }
    }

    private fun named(kind: String, token: String?, number: Int, unknownFallback: String): BindingName =
        if (token != null) BindingName("$PREFIX$kind.$token", fallback = fallbackOf(kind, token))
        else BindingName("$PREFIX$kind.unknown", number, String.format(unknownFallback, number))

    /** Readable English from the token, so text stays usable when the tables are missing ("left_shift" -> "Left Shift"). */
    private fun fallbackOf(kind: String, token: String): String {
        val words = token.split('_', '.').joinToString(" ") { w -> if (w.length <= 2) w.uppercase() else w.replaceFirstChar(Char::uppercase) }
        return if (kind == "mouse") "Mouse $words" else words
    }
}
