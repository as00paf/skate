package com.pafoid.skate.engine.input.listeners

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.input.ButtonStates
import com.pafoid.skate.engine.input.GamepadRegistry
import org.lwjgl.glfw.GLFW.GLFW_CONNECTED
import org.lwjgl.glfw.GLFW.GLFW_DISCONNECTED
import org.lwjgl.glfw.GLFW.GLFW_JOYSTICK_LAST
import org.lwjgl.glfw.GLFW.glfwGetGamepadState
import org.lwjgl.glfw.GLFW.glfwGetJoystickAxes
import org.lwjgl.glfw.GLFW.glfwGetJoystickButtons
import org.lwjgl.glfw.GLFW.glfwGetJoystickName
import org.lwjgl.glfw.GLFW.glfwJoystickIsGamepad
import org.lwjgl.glfw.GLFW.glfwJoystickPresent
import org.lwjgl.glfw.GLFW.glfwSetJoystickCallback
import org.lwjgl.glfw.GLFWGamepadState
import java.nio.ByteBuffer
import java.nio.FloatBuffer

class GamepadListener(private val logger: LoggerService) {
    val registry = GamepadRegistry(GLFW_JOYSTICK_LAST + 1)
    private val buttonStates = ButtonStates(GLFW_JOYSTICK_LAST + 1)
    private var initialized = false
    private val gamepadState: GLFWGamepadState = GLFWGamepadState.create()
    /** Joysticks GLFW has a gamepad mapping for: read through [gamepadState], axes snapshotted in [mappedAxes]. */
    private val mapped = BooleanArray(GLFW_JOYSTICK_LAST + 1)
    private val mappedAxes = Array(GLFW_JOYSTICK_LAST + 1) { FloatArray(AXIS_COUNT) }

    fun init() {
        if (initialized) return

        registry.addListener { e ->
            if (e.connected) {
                logger.log("Joystick ${e.jid} connected: ${e.name}")
            } else {
                clearJoystickButtons(e.jid)
                logger.log("Joystick ${e.jid} disconnected")
            }
        }

        glfwSetJoystickCallback { jid, event ->
            when (event) {
                GLFW_CONNECTED -> registry.setPresent(jid, true) { glfwGetJoystickName(jid) }
                GLFW_DISCONNECTED -> registry.setPresent(jid, false)
            }
        }

        initialized = true
        refreshConnectedGamepads()
    }

    fun update() {
        if (!initialized) init()
        refreshConnectedGamepads()

        for (i in 0..GLFW_JOYSTICK_LAST) {
            if (!registry.isPresent(i)) {
                mapped[i] = false
                clearJoystickButtons(i)
                continue
            }

            // A mapped pad reads the standard layout (SDL mapping database) whatever the device; INP-21.
            mapped[i] = glfwJoystickIsGamepad(i) && glfwGetGamepadState(i, gamepadState)
            if (mapped[i]) {
                for (a in 0 until AXIS_COUNT) mappedAxes[i][a] = gamepadState.axes(a)
                buttonStates.update(
                    i,
                    { b -> GamepadLayout.isDown(b) { gamepadState.buttons(it) == 1.toByte() } },
                    GamepadConstants.BUTTON_COUNT,
                )
                continue
            }

            val buttons: ByteBuffer? = glfwGetJoystickButtons(i)
            if (buttons != null) {
                val base = buttons.position()
                buttonStates.update(i, { buttons.get(base + it) == 1.toByte() }, buttons.remaining())
            }
        }
    }

    fun isGamepadPresent(jid: Int): Boolean = registry.isPresent(jid)

    /** Joystick id behind logical pad [pad] (0 = primary), or -1. Survives replugging into another slot. */
    fun joystickForPad(pad: Int): Int = registry.joystickForPad(pad)

    /** Axes of [jid] (a copy): the standard gamepad layout for a mapped pad, else the raw joystick axes. */
    fun getAxes(jid: Int): FloatArray? {
        if (!isGamepadPresent(jid)) return null
        if (mapped[jid]) return mappedAxes[jid].copyOf()
        val axes: FloatBuffer? = glfwGetJoystickAxes(jid)
        return if (axes != null) {
            val array = FloatArray(axes.remaining())
            axes.get(array)
            array
        } else null
    }

    /** One axis of [jid], 0 when absent; no allocation for a mapped pad. */
    fun getAxis(jid: Int, axis: Int): Float {
        if (!isGamepadPresent(jid)) return 0f
        if (mapped[jid]) return mappedAxes[jid].getOrNull(axis) ?: 0f
        return getAxes(jid)?.getOrNull(axis) ?: 0f
    }

    fun getButtons(jid: Int): BooleanArray? {
        if (!isGamepadPresent(jid)) return null
        return buttonStates.buttons(jid)
    }

    fun buttonPressed(jid: Int, button: Int): Boolean = isGamepadPresent(jid) && buttonStates.isDown(jid, button)

    fun buttonBeginPress(jid: Int, button: Int): Boolean = isGamepadPresent(jid) && buttonStates.beginPress(jid, button)

    fun buttonWasPressed(jid: Int, button: Int): Boolean = isGamepadPresent(jid) && buttonStates.changed(jid, button)

    fun refreshConnectedGamepads() {
        for (i in 0..GLFW_JOYSTICK_LAST) {
            registry.setPresent(i, glfwJoystickPresent(i)) { glfwGetJoystickName(i) }
        }
    }

    private fun clearJoystickButtons(jid: Int) = buttonStates.clear(jid)

    private companion object {
        const val AXIS_COUNT = 6
    }
}
