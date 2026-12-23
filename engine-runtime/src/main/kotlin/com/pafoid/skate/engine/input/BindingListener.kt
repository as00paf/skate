package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.input.listeners.GamepadConstants
import kotlin.math.abs
import kotlin.math.sign

/**
 * Waits for the player's next key, mouse button, gamepad button or stick push, to bind it to an action.
 *
 * Everything that reads the devices through [gate] sees them at rest while it listens, and whatever is still held
 * when it stops stays hidden until it is let go: the press that is bound, or that cancels, triggers no action and
 * closes no menu. What is held when it starts (the Enter that chose "Rebind") does not count until pressed again.
 *
 * Escape and gamepad Start always cancel, so they are never captured. F11 is not captured either: the game launcher
 * keeps it for fullscreen. Main thread only.
 */
class BindingListener(private val raw: RawInput) {
    private class Request(val scheme: InputScheme?, var secondsLeft: Float, val onDone: (ActionBinding?) -> Unit)

    private var request: Request? = null

    private val heldBefore = HashSet<ActionBinding>()

    private val hiddenUntilReleased = HashSet<ActionBinding>()

    val isListening: Boolean get() = request != null

    /** True while it listens or a press it saw is still held: typed text is then not for the game. */
    val isBlocking: Boolean get() = isListening || hiddenUntilReleased.isNotEmpty()

    /**
     * Calls [onDone] once with the next press, or with null when it is cancelled. [scheme] limits it to the keyboard
     * and mouse or to the gamepads; null takes any. A [timeout] above 0 cancels it after that many seconds. A request
     * already waiting is cancelled. Returns the function that cancels this request, without effect once it is done.
     */
    fun listen(scheme: InputScheme? = null, timeout: Float = 0f, onDone: (ActionBinding?) -> Unit): () -> Unit {
        cancel()
        val started = Request(scheme, if (timeout > 0f) timeout else Float.POSITIVE_INFINITY, onDone)
        heldBefore.clear()
        heldBefore += SOURCES.filter { isDown(it) }
        request = started
        return { if (request === started) cancel() }
    }

    fun cancel() {
        if (isListening) finish(null)
    }

    /** Once per frame, after the devices are polled and before anything reads [gate]. */
    fun update(dt: Float) {
        hiddenUntilReleased.removeIf { !isDown(it) }
        val waiting = request ?: return
        heldBefore.removeIf { !isDown(it) }
        waiting.secondsLeft -= dt
        val pressed = SOURCES.filter { it !in heldBefore && isDown(it, CAPTURE_PUSH) }
        val captured = pressed.firstOrNull { it != FULLSCREEN && (waiting.scheme ?: it.scheme()) == it.scheme() }
        when {
            pressed.any { it in CANCELS } || waiting.secondsLeft <= 0f -> finish(null)
            captured != null -> finish(directed(captured))
        }
    }

    /** [input] as the game may see it: at rest while this listens. */
    fun gate(input: RawInput): RawInput = Gate(input)

    private fun finish(result: ActionBinding?) {
        val done = request ?: return
        request = null
        heldBefore.clear()
        hiddenUntilReleased += SOURCES.filter { isDown(it) }
        done.onDone(result)
    }

    private fun isDown(source: ActionBinding, push: Float = RELEASED_BELOW): Boolean = when (source) {
        is ActionBinding.Key -> raw.isKeyDown(source.key)
        is ActionBinding.MouseButton -> raw.isMouseButtonDown(source.button)
        is ActionBinding.GamepadButton -> PADS.any { raw.isGamepadButtonDown(source.button, it) }
        is ActionBinding.GamepadAxis -> PADS.any { isPushed(source.axis, raw.gamepadAxis(source.axis, it), push) }
    }

    private fun isPushed(axis: Int, value: Float, push: Float): Boolean =
        if (axis in TRIGGERS) value >= push else abs(value) >= push

    private fun directed(source: ActionBinding): ActionBinding {
        if (source !is ActionBinding.GamepadAxis) return source
        val value = PADS.map { raw.gamepadAxis(source.axis, it) }.maxBy { abs(it) }
        return source.copy(scale = sign(value))
    }

    private inline fun passes(source: () -> ActionBinding): Boolean =
        !isBlocking || (!isListening && source() !in hiddenUntilReleased)

    private inner class Gate(private val input: RawInput) : RawInput by input {
        override fun isKeyDown(key: Int) = passes { ActionBinding.Key(key) } && input.isKeyDown(key)

        override fun wasKeyPressed(key: Int) = passes { ActionBinding.Key(key) } && input.wasKeyPressed(key)

        override fun isMouseButtonDown(button: Int) =
            passes { ActionBinding.MouseButton(button) } && input.isMouseButtonDown(button)

        override fun wasMouseButtonPressed(button: Int) =
            passes { ActionBinding.MouseButton(button) } && input.wasMouseButtonPressed(button)

        override fun mouseDeltaX() = if (isListening) 0f else input.mouseDeltaX()

        override fun mouseDeltaY() = if (isListening) 0f else input.mouseDeltaY()

        override fun scrollY() = if (isListening) 0f else input.scrollY()

        override fun gamepadAxis(axis: Int, pad: Int) =
            if (passes { ActionBinding.GamepadAxis(axis) }) input.gamepadAxis(axis, pad) else 0f

        override fun isGamepadButtonDown(button: Int, pad: Int) =
            passes { ActionBinding.GamepadButton(button) } && input.isGamepadButtonDown(button, pad)

        override fun wasGamepadButtonPressed(button: Int, pad: Int) =
            passes { ActionBinding.GamepadButton(button) } && input.wasGamepadButtonPressed(button, pad)
    }

    private companion object {
        const val CAPTURE_PUSH = 0.7f
        const val RELEASED_BELOW = 0.3f
        const val MOUSE_BUTTONS = 8
        const val KEY_F11 = 300

        val PADS = 0 until MAX_LOCAL_PLAYERS
        val TRIGGERS = setOf(GamepadConstants.AXIS_LEFT_TRIGGER, GamepadConstants.AXIS_RIGHT_TRIGGER)
        val FULLSCREEN = ActionBinding.Key(KEY_F11)
        val CANCELS = setOf(
            ActionBinding.Key(Keys.ESCAPE), ActionBinding.GamepadButton(GamepadConstants.BUTTON_START),
        )
        val SOURCES: List<ActionBinding> = KEY_CODES.map { ActionBinding.Key(it) } +
            (0 until MOUSE_BUTTONS).map { ActionBinding.MouseButton(it) } +
            (0 until GamepadConstants.BUTTON_COUNT).map { ActionBinding.GamepadButton(it) } +
            (GamepadConstants.AXIS_LEFT_X..GamepadConstants.AXIS_RIGHT_TRIGGER).map { ActionBinding.GamepadAxis(it) }
    }
}
