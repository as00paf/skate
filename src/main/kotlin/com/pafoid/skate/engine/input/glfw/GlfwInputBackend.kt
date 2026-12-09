package com.pafoid.skate.engine.input.glfw

import com.pafoid.skate.engine.input.CursorMode
import com.pafoid.skate.engine.input.InputBackend
import com.pafoid.skate.engine.input.listeners.GamepadLayout
import com.pafoid.skate.engine.input.listeners.KeyListener
import com.pafoid.skate.engine.input.listeners.MouseListener
import org.lwjgl.glfw.GLFW.GLFW_CONNECTED
import org.lwjgl.glfw.GLFW.GLFW_CURSOR
import org.lwjgl.glfw.GLFW.GLFW_CURSOR_DISABLED
import org.lwjgl.glfw.GLFW.GLFW_CURSOR_HIDDEN
import org.lwjgl.glfw.GLFW.GLFW_CURSOR_NORMAL
import org.lwjgl.glfw.GLFW.GLFW_DISCONNECTED
import org.lwjgl.glfw.GLFW.GLFW_JOYSTICK_LAST
import org.lwjgl.glfw.GLFW.glfwGetCurrentContext
import org.lwjgl.glfw.GLFW.glfwGetGamepadState
import org.lwjgl.glfw.GLFW.glfwGetInputMode
import org.lwjgl.glfw.GLFW.glfwGetJoystickAxes
import org.lwjgl.glfw.GLFW.glfwGetJoystickButtons
import org.lwjgl.glfw.GLFW.glfwGetJoystickName
import org.lwjgl.glfw.GLFW.glfwJoystickIsGamepad
import org.lwjgl.glfw.GLFW.glfwJoystickPresent
import org.lwjgl.glfw.GLFW.glfwSetCharCallback
import org.lwjgl.glfw.GLFW.glfwSetCursorPosCallback
import org.lwjgl.glfw.GLFW.glfwSetInputMode
import org.lwjgl.glfw.GLFW.glfwSetJoystickCallback
import org.lwjgl.glfw.GLFW.glfwSetKeyCallback
import org.lwjgl.glfw.GLFW.glfwSetMouseButtonCallback
import org.lwjgl.glfw.GLFW.glfwSetScrollCallback
import org.lwjgl.glfw.GLFWGamepadState

/**
 * The desktop [InputBackend] (INP-24): GLFW callbacks on [window] for keys, text and the mouse, GLFW joysticks with
 * the SDL gamepad mappings, and the cursor mode of [window]. The only input file that imports GLFW
 * (`InputBackendIsolationGuardTest`).
 */
class GlfwInputBackend : InputBackend {

    /** The game or editor window, set by the host before [attach]; until then the current context's window. */
    var window: Long = 0L

    private fun target(): Long = window.takeIf { it != 0L } ?: glfwGetCurrentContext()

    /** Created on first use: native memory, and the tests that build an `InputProvider` never read a pad. */
    private val gamepadState: GLFWGamepadState by lazy { GLFWGamepadState.create() }

    override val joystickSlots: Int = GLFW_JOYSTICK_LAST + 1

    override fun attach(keys: KeyListener, mouse: MouseListener) {
        val w = target()
        if (w == 0L) return
        glfwSetCursorPosCallback(w) { _, x, y -> mouse.mousePosCallback(w, x, y) }
        glfwSetMouseButtonCallback(w) { _, button, action, mods -> mouse.mouseButtonCallback(w, button, action, mods) }
        glfwSetScrollCallback(w) { _, x, y -> mouse.mouseScrollCallback(w, x, y) }
        glfwSetKeyCallback(w) { _, key, scanCode, action, mods -> keys.keyCallback(w, key, scanCode, action, mods) }
        glfwSetCharCallback(w) { _, codePoint -> keys.charCallback(w, codePoint) }
    }

    override fun setConnectionCallback(callback: (jid: Int, connected: Boolean) -> Unit) {
        glfwSetJoystickCallback { jid, event ->
            when (event) {
                GLFW_CONNECTED -> callback(jid, true)
                GLFW_DISCONNECTED -> callback(jid, false)
            }
        }
    }

    override fun isJoystickPresent(jid: Int): Boolean = glfwJoystickPresent(jid)

    override fun joystickName(jid: Int): String? = glfwGetJoystickName(jid)

    override fun readGamepad(jid: Int, axes: FloatArray, buttons: BooleanArray): Boolean {
        val state = gamepadState
        if (!glfwJoystickIsGamepad(jid) || !glfwGetGamepadState(jid, state)) return false
        for (a in axes.indices) axes[a] = if (a < GLFW_GAMEPAD_AXES) state.axes(a) else 0f
        for (b in buttons.indices) buttons[b] = GamepadLayout.isDown(b) { state.buttons(it) == 1.toByte() }
        return true
    }

    override fun joystickAxes(jid: Int): FloatArray? = glfwGetJoystickAxes(jid)?.let { b -> FloatArray(b.remaining()).also { b.get(b.position(), it) } }

    override fun joystickButtons(jid: Int): BooleanArray? =
        glfwGetJoystickButtons(jid)?.let { b -> val base = b.position(); BooleanArray(b.remaining()) { b.get(base + it) == 1.toByte() } }

    override fun cursorMode(): CursorMode {
        val w = target()
        if (w == 0L) return CursorMode.NORMAL
        return cursorModeOf(glfwGetInputMode(w, GLFW_CURSOR))
    }

    override fun setCursorMode(mode: CursorMode): Boolean {
        val w = target()
        if (w == 0L) return false
        glfwSetInputMode(w, GLFW_CURSOR, glfwCursorValue(mode))
        return true
    }
}

private const val GLFW_GAMEPAD_AXES = 6

/** GLFW's `GLFW_CURSOR` value for [mode]. */
internal fun glfwCursorValue(mode: CursorMode): Int = when (mode) {
    CursorMode.NORMAL -> GLFW_CURSOR_NORMAL
    CursorMode.HIDDEN -> GLFW_CURSOR_HIDDEN
    CursorMode.CAPTURED -> GLFW_CURSOR_DISABLED
}

/** The [CursorMode] of a GLFW `GLFW_CURSOR` value; unknown values read as [CursorMode.NORMAL]. */
internal fun cursorModeOf(value: Int): CursorMode = CursorMode.entries.firstOrNull { glfwCursorValue(it) == value } ?: CursorMode.NORMAL
