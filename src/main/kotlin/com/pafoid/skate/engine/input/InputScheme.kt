package com.pafoid.skate.engine.input

import kotlin.math.abs

/** The device family that drives gameplay (INP-20): only one at a time, so keyboard and pad never mix. */
enum class InputScheme { KEYBOARD_MOUSE, GAMEPAD }

/** How the active [InputScheme] is chosen: follow the last used device, or pinned by a setting. */
enum class InputSchemeMode(val id: String) {
    AUTO("auto"), KEYBOARD_MOUSE("keyboard"), GAMEPAD("gamepad");

    companion object {
        fun byId(id: String?): InputSchemeMode = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

/** Which scheme reads a binding; mouse buttons belong to the keyboard scheme. */
fun ActionBinding.scheme(): InputScheme = when (this) {
    is ActionBinding.Key, is ActionBinding.MouseButton -> InputScheme.KEYBOARD_MOUSE
    is ActionBinding.GamepadButton, is ActionBinding.GamepadAxis -> InputScheme.GAMEPAD
}

/**
 * Decides which [InputScheme] is active (INP-20). In [InputSchemeMode.AUTO] the scheme switches to the device that
 * was used last; a pinned mode always wins, except that [InputScheme.GAMEPAD] falls back to the keyboard while no pad
 * is connected, so the game never ends up with no way to play. Call [update] once per frame.
 */
class InputSchemeTracker(
    mode: InputSchemeMode = InputSchemeMode.AUTO,
    private val stickThreshold: Float = 0.5f,
    private val mouseThreshold: Float = 1f,
) {
    var mode: InputSchemeMode = mode
        set(value) {
            if (field != value) revision++
            field = value
        }

    private var lastUsed = InputScheme.KEYBOARD_MOUSE
    private var padConnected = false

    /** Incremented whenever [active] may have changed, so readers can invalidate what they cached. */
    var revision: Int = 0
        private set

    val active: InputScheme
        get() = when (mode) {
            InputSchemeMode.AUTO -> if (lastUsed == InputScheme.GAMEPAD && padConnected) InputScheme.GAMEPAD else InputScheme.KEYBOARD_MOUSE
            InputSchemeMode.KEYBOARD_MOUSE -> InputScheme.KEYBOARD_MOUSE
            InputSchemeMode.GAMEPAD -> if (padConnected) InputScheme.GAMEPAD else InputScheme.KEYBOARD_MOUSE
        }

    fun update(raw: RawInput) {
        val before = active
        padConnected = raw.isGamepadConnected()
        // Keyboard wins a tie so a pad that drifts or a mouse nudge while both report cannot flip-flop each frame.
        when {
            keyboardUsed(raw) -> lastUsed = InputScheme.KEYBOARD_MOUSE
            padConnected && gamepadUsed(raw) -> lastUsed = InputScheme.GAMEPAD
        }
        if (active != before) revision++
    }

    private fun keyboardUsed(raw: RawInput): Boolean =
        (KEY_RANGE.any(raw::isKeyDown)) ||
            raw.isMouseButtonDown(0) || raw.isMouseButtonDown(1) || raw.isMouseButtonDown(2) ||
            abs(raw.mouseDeltaX()) >= mouseThreshold || abs(raw.mouseDeltaY()) >= mouseThreshold

    private fun gamepadUsed(raw: RawInput): Boolean =
        (0..14).any { raw.isGamepadButtonDown(it) } ||
            (0..3).any { abs(raw.gamepadAxis(it)) >= stickThreshold } ||
            raw.gamepadAxis(4) >= stickThreshold || raw.gamepadAxis(5) >= stickThreshold

    private companion object {
        val KEY_RANGE = 32..348
    }
}
