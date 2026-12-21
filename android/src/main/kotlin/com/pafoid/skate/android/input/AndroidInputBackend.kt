package com.pafoid.skate.android.input

import android.view.InputDevice
import com.pafoid.skate.engine.input.CursorMode
import com.pafoid.skate.engine.input.InputBackend
import com.pafoid.skate.engine.input.RumbleBackend
import com.pafoid.skate.engine.input.listeners.KeyListener
import com.pafoid.skate.engine.input.listeners.MouseListener

object AndroidInput {
    val state = AndroidInputState()
}

class AndroidInputBackend(private val state: AndroidInputState = AndroidInput.state) : InputBackend {
    private var mouse: MouseListener? = null
    private var connection: ((jid: Int, connected: Boolean) -> Unit)? = null

    override fun attach(keys: KeyListener, mouse: MouseListener) {
        this.mouse = mouse
    }

    override fun pollEvents() = state.poll(mouse)

    override val joystickSlots: Int get() = state.slots

    override fun setConnectionCallback(callback: (jid: Int, connected: Boolean) -> Unit) {
        connection = callback
        state.connectionCallback = callback
    }

    override fun detach() {
        if (state.connectionCallback === connection) state.connectionCallback = null
        connection = null
        mouse = null
    }

    override fun isJoystickPresent(jid: Int): Boolean = state.isPresent(jid)

    override fun joystickName(jid: Int): String? = state.name(jid)

    override fun readGamepad(jid: Int, axes: FloatArray, buttons: BooleanArray): Boolean = state.readGamepad(jid, axes, buttons)

    override fun joystickAxes(jid: Int): FloatArray? = null

    override fun joystickButtons(jid: Int): BooleanArray? = null

    override fun cursorMode(): CursorMode = CursorMode.NORMAL

    override fun setCursorMode(mode: CursorMode): Boolean = false

    override val rumble: RumbleBackend = AndroidRumble { jid -> state.deviceId(jid)?.let { InputDevice.getDevice(it)?.vibratorManager } }
}
