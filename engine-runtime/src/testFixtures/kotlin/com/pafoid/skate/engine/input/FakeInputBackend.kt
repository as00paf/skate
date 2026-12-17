package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.input.listeners.KeyListener
import com.pafoid.skate.engine.input.listeners.MouseListener

class FakeInputBackend(override val joystickSlots: Int = 4) : InputBackend {

    class Pad(var name: String = "Pad", var mapped: Boolean = true) {
        val axes = FloatArray(6)
        val buttons = BooleanArray(com.pafoid.skate.engine.input.listeners.GamepadConstants.BUTTON_COUNT)
        var rawAxes = floatArrayOf()
        var rawButtons = booleanArrayOf()
    }

    val pads = HashMap<Int, Pad>()
    var keys: KeyListener? = null
    var mouse: MouseListener? = null
    var hasWindow = true
    var cursor = CursorMode.NORMAL
    var cursorSets = 0
    private var connection: (Int, Boolean) -> Unit = { _, _ -> }
    /** Runs in [pollEvents], as a backend delivering queued events would. */
    var onPoll: () -> Unit = {}
    override var rumble: RumbleBackend = NoOpRumbleBackend

    var detaches = 0

    override fun pollEvents() = onPoll()

    override fun detach() { detaches++ }

    override fun attach(keys: KeyListener, mouse: MouseListener) {
        this.keys = keys
        this.mouse = mouse
    }

    override fun setConnectionCallback(callback: (jid: Int, connected: Boolean) -> Unit) { connection = callback }

    /** Plugs [pad] into [jid] and fires the connection callback, as a hot-plug does. */
    fun plug(jid: Int, pad: Pad) { pads[jid] = pad; connection(jid, true) }

    fun unplug(jid: Int) { pads.remove(jid); connection(jid, false) }

    override fun isJoystickPresent(jid: Int) = jid in pads
    override fun joystickName(jid: Int) = pads[jid]?.name

    override fun readGamepad(jid: Int, axes: FloatArray, buttons: BooleanArray): Boolean {
        val pad = pads[jid]?.takeIf { it.mapped } ?: return false
        pad.axes.copyInto(axes)
        pad.buttons.copyInto(buttons)
        return true
    }

    override fun joystickAxes(jid: Int) = pads[jid]?.rawAxes?.copyOf()
    override fun joystickButtons(jid: Int) = pads[jid]?.rawButtons?.copyOf()

    override fun cursorMode() = if (hasWindow) cursor else CursorMode.NORMAL

    override fun setCursorMode(mode: CursorMode): Boolean {
        if (!hasWindow) return false
        cursor = mode
        cursorSets++
        return true
    }
}
