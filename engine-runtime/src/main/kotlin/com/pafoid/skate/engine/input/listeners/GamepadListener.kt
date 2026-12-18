package com.pafoid.skate.engine.input.listeners

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.input.ButtonStates
import com.pafoid.skate.engine.input.GamepadRegistry
import com.pafoid.skate.engine.input.InputBackend
import com.pafoid.skate.engine.input.PlayerSlots

private const val AXIS_COUNT = 6

class GamepadListener(private val logger: LoggerService, private val backend: InputBackend) {
    private val slots = backend.joystickSlots
    val registry = GamepadRegistry(slots)
    private val buttonStates = ButtonStates(slots)
    private var initialized = false
    /** Joysticks with a standard gamepad layout: read through [InputBackend.readGamepad], axes snapshotted here. */
    private val mapped = BooleanArray(slots)
    private val mappedAxes = Array(slots) { FloatArray(AXIS_COUNT) }
    private val mappedButtons = BooleanArray(GamepadConstants.BUTTON_COUNT)

    /** Local players' pads, seated as pads connect (pads already connected at start in joystick-id order). */
    val players = PlayerSlots()

    init {
        registry.addListener { e -> if (e.connected) players.connect(e.jid, e.name) else players.disconnect(e.jid) }
    }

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

        backend.setConnectionCallback { jid, connected ->
            if (connected) registry.setPresent(jid, true) { backend.joystickName(jid) } else registry.setPresent(jid, false)
        }

        initialized = true
        refreshConnectedGamepads()
    }

    fun update() {
        if (!initialized) init()
        refreshConnectedGamepads()

        for (i in 0 until slots) {
            if (!registry.isPresent(i)) {
                mapped[i] = false
                clearJoystickButtons(i)
                continue
            }

            // A mapped pad reads the standard layout (SDL mapping database on desktop) whatever the device.
            mapped[i] = backend.readGamepad(i, mappedAxes[i], mappedButtons)
            if (mapped[i]) {
                buttonStates.update(i, { b -> mappedButtons[b] }, GamepadConstants.BUTTON_COUNT)
                continue
            }

            val buttons = backend.joystickButtons(i)
            if (buttons != null) buttonStates.update(i, { buttons[it] }, buttons.size)
        }
    }

    fun isGamepadPresent(jid: Int): Boolean = registry.isPresent(jid)

    /** Joystick id behind logical pad [pad] (0 = primary), or -1. Survives replugging into another slot. */
    fun joystickForPad(pad: Int): Int = registry.joystickForPad(pad)

    /** Axes of [jid] (a copy): the standard gamepad layout for a mapped pad, else the raw joystick axes. */
    fun getAxes(jid: Int): FloatArray? {
        if (!isGamepadPresent(jid)) return null
        if (mapped[jid]) return mappedAxes[jid].copyOf()
        return backend.joystickAxes(jid)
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

    fun refreshConnectedGamepads() {
        for (i in 0 until slots) {
            registry.setPresent(i, backend.isJoystickPresent(i)) { backend.joystickName(i) }
        }
    }

    private fun clearJoystickButtons(jid: Int) = buttonStates.clear(jid)
}
