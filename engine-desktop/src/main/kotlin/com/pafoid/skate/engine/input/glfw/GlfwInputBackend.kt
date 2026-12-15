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
 * The desktop [InputBackend]: GLFW callbacks on [window] for keys, text and the mouse, GLFW joysticks with
 * the SDL gamepad mappings, and the cursor mode of [window]. The only input file that imports GLFW
 * (`InputBackendIsolationGuardTest`).
 */
class GlfwInputBackend : InputBackend {

    /** The game or editor window, set by the host before [attach]; until then the current context's window. */
    var window: Long = 0L

    override fun bindWindow(handle: Long) {
        window = handle
    }

    private fun target(): Long = window.takeIf { it != 0L } ?: glfwGetCurrentContext()

    /** Created on first use: native memory, and the tests that build an `InputProvider` never read a pad. */
    private val gamepadState: GLFWGamepadState by lazy { GLFWGamepadState.create() }

    override val joystickSlots: Int = GLFW_JOYSTICK_LAST + 1

    // The GLFW callbacks reach the engine only through these, so [detach] cuts them without a GLFW call: the editor
    // destroys its engine after GLFW is terminated, and ImGui chains the window's callbacks.
    private var keys: KeyListener? = null
    private var mouse: MouseListener? = null
    private var connection: ((jid: Int, connected: Boolean) -> Unit)? = null

    override fun attach(keys: KeyListener, mouse: MouseListener) {
        val w = target()
        if (w == 0L) return
        this.keys = keys
        this.mouse = mouse
        glfwSetCursorPosCallback(w) { _, x, y -> this.mouse?.mousePosCallback(w, x, y) }
        glfwSetMouseButtonCallback(w) { _, button, action, mods -> this.mouse?.mouseButtonCallback(w, button, action, mods) }
        glfwSetScrollCallback(w) { _, x, y -> this.mouse?.mouseScrollCallback(w, x, y) }
        glfwSetKeyCallback(w) { _, key, scanCode, action, mods -> this.keys?.keyCallback(w, key, scanCode, action, mods) }
        glfwSetCharCallback(w) { _, codePoint -> this.keys?.charCallback(w, codePoint) }
    }

    override fun setConnectionCallback(callback: (jid: Int, connected: Boolean) -> Unit) {
        connection = callback
        glfwSetJoystickCallback { jid, event -> deliverConnection(jid, event) }
    }

    /** Forwards a GLFW joystick [event] to the connection callback, until [detach]. */
    internal fun deliverConnection(jid: Int, event: Int) {
        val callback = connection ?: return
        when (event) {
            GLFW_CONNECTED -> callback(jid, true)
            GLFW_DISCONNECTED -> callback(jid, false)
        }
    }

    /** True while an engine's listeners or connection callback are attached. */
    internal val isAttached: Boolean get() = keys != null || mouse != null || connection != null

    override fun detach() {
        keys = null
        mouse = null
        connection = null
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

internal fun glfwCursorValue(mode: CursorMode): Int = when (mode) {
    CursorMode.NORMAL -> GLFW_CURSOR_NORMAL
    CursorMode.HIDDEN -> GLFW_CURSOR_HIDDEN
    CursorMode.CAPTURED -> GLFW_CURSOR_DISABLED
}

/** Unknown values read as [CursorMode.NORMAL]. */
internal fun cursorModeOf(value: Int): CursorMode = CursorMode.entries.firstOrNull { glfwCursorValue(it) == value } ?: CursorMode.NORMAL
