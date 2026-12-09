package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.input.listeners.KeyListener
import com.pafoid.skate.engine.input.listeners.MouseListener

/**
 * The platform input seam (TLG-12 §6, slice 4): what the engine asks of the device layer. Desktop is
 * [com.pafoid.skate.engine.input.glfw.GlfwInputBackend]; Android brings its own (AND-4). Nothing above it imports a
 * platform API.
 *
 * Key, text and pointer **events** go the other way: the backend pushes them into [KeyListener] and [MouseListener]
 * from [attach], in the engine's codes: GLFW key and mouse-button numbers ([Keys]) and [KeyAction] values. Gamepads
 * and the cursor are **polled** through the other members, once per frame by [InputProvider].
 */
interface InputBackend {

    /** Starts delivering the platform's key, text and pointer events to [keys] and [mouse]. */
    fun attach(keys: KeyListener, mouse: MouseListener)

    /** Number of joystick slots; joystick ids run 0 until this. */
    val joystickSlots: Int

    /** [callback] (joystick id, connected) is called when a pad is plugged in or out. */
    fun setConnectionCallback(callback: (jid: Int, connected: Boolean) -> Unit)

    fun isJoystickPresent(jid: Int): Boolean

    /** Device name, or null when unknown. */
    fun joystickName(jid: Int): String?

    /**
     * Reads [jid] in the standard gamepad layout when the platform knows one for this device: [axes]
     * ([GamepadConstants] axis order, sticks -1..1, triggers -1..1) and [buttons] ([GamepadConstants] button order,
     * [GamepadConstants.BUTTON_COUNT] long). False, with nothing written, when the device has no standard layout.
     */
    fun readGamepad(jid: Int, axes: FloatArray, buttons: BooleanArray): Boolean

    /** Raw axes of a device without a standard layout, or null. */
    fun joystickAxes(jid: Int): FloatArray?

    /** Raw buttons of a device without a standard layout, or null. */
    fun joystickButtons(jid: Int): BooleanArray?

    /** The cursor's mode; [CursorMode.NORMAL] when there is no window or cursor. */
    fun cursorMode(): CursorMode

    /** Sets the cursor's mode. False when there is no window to apply it to. */
    fun setCursorMode(mode: CursorMode): Boolean
}

/** Key event actions as [KeyListener] and [MouseListener] take them (the GLFW values). */
object KeyAction {
    const val RELEASE = 0
    const val PRESS = 1
    const val REPEAT = 2
}
