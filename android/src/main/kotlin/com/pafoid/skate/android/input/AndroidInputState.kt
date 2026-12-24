package com.pafoid.skate.android.input

import com.pafoid.skate.engine.input.KeyAction
import com.pafoid.skate.engine.input.MouseButtons
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.input.listeners.MouseListener

enum class TouchKind { DOWN, MOVE, UP, CANCEL }

class AndroidInputState(val slots: Int = MAX_PADS) {
    private sealed interface Event
    private object Reset : Event
    private class Connected(val deviceId: Int, val name: String) : Event
    private class Disconnected(val deviceId: Int) : Event
    private class Key(val deviceId: Int, val keyCode: Int, val down: Boolean) : Event
    private class Motion(val deviceId: Int, val raw: FloatArray) : Event
    private class Touch(val kind: TouchKind, val x: Float, val y: Float) : Event

    private val lock = Any()
    private val queue = ArrayDeque<Event>()

    private val deviceOfSlot = IntArray(slots) { NO_DEVICE }
    private val names = arrayOfNulls<String>(slots)
    private val pads = Array(slots) { Pad() }
    private val pressedThisPoll = HashSet<Long>()

    var connectionCallback: ((jid: Int, connected: Boolean) -> Unit)? = null

    fun reset() = offer(Reset)

    fun deviceAdded(deviceId: Int, name: String) = offer(Connected(deviceId, name))

    fun deviceRemoved(deviceId: Int) = offer(Disconnected(deviceId))

    fun key(deviceId: Int, keyCode: Int, down: Boolean) = offer(Key(deviceId, keyCode, down))

    fun motion(deviceId: Int, raw: FloatArray) = synchronized(lock) {
        val last = queue.lastOrNull()
        if (last is Motion && last.deviceId == deviceId) raw.copyInto(last.raw) else push(Motion(deviceId, raw.copyOf()))
    }

    fun touch(kind: TouchKind, x: Float, y: Float) = synchronized(lock) {
        val last = queue.lastOrNull()
        if (kind == TouchKind.MOVE && last is Touch && last.kind == TouchKind.MOVE) queue.removeLast()
        push(Touch(kind, x, y))
    }

    private fun offer(event: Event) = synchronized(lock) { push(event) }

    private fun push(event: Event) {
        if (queue.size >= MAX_QUEUED) queue.removeFirst()
        queue.addLast(event)
    }

    fun poll(mouse: MouseListener?) {
        pressedThisPoll.clear()
        while (true) {
            val event = synchronized(lock) {
                val next = queue.firstOrNull() ?: return
                if (releasesThisPoll(next)) return
                queue.removeFirst()
            }
            apply(event, mouse)
        }
    }

    fun isPresent(jid: Int): Boolean = jid in 0 until slots && deviceOfSlot[jid] != NO_DEVICE

    fun name(jid: Int): String? = if (isPresent(jid)) names[jid] else null

    fun deviceId(jid: Int): Int? = if (isPresent(jid)) deviceOfSlot[jid] else null

    fun readGamepad(jid: Int, axes: FloatArray, buttons: BooleanArray): Boolean {
        if (!isPresent(jid)) return false
        pads[jid].read(axes, buttons)
        return true
    }

    private fun releasesThisPoll(event: Event): Boolean = when (event) {
        is Key -> !event.down && keyId(event.deviceId, event.keyCode) in pressedThisPoll
        is Touch -> (event.kind == TouchKind.UP || event.kind == TouchKind.CANCEL) && TOUCH_ID in pressedThisPoll
        else -> false
    }

    private fun apply(event: Event, mouse: MouseListener?) {
        when (event) {
            Reset -> for (jid in 0 until slots) disconnect(jid)
            is Connected -> connect(event.deviceId, event.name)
            is Disconnected -> slotOf(event.deviceId).takeIf { it >= 0 }?.let(::disconnect)
            is Key -> {
                val pad = padFor(event.deviceId) ?: return
                if (event.down) pressedThisPoll += keyId(event.deviceId, event.keyCode)
                pad.key(event.keyCode, event.down)
            }
            is Motion -> padFor(event.deviceId)?.raw?.let { event.raw.copyInto(it) }
            is Touch -> touch(event, mouse ?: return)
        }
    }

    private fun touch(event: Touch, mouse: MouseListener) {
        mouse.touch = true
        if (event.kind == TouchKind.DOWN) mouse.discardNextDelta()
        mouse.mousePosCallback(WINDOW, event.x.toDouble(), event.y.toDouble())
        when (event.kind) {
            TouchKind.DOWN -> {
                pressedThisPoll += TOUCH_ID
                mouse.mouseButtonCallback(WINDOW, MouseButtons.LEFT, KeyAction.PRESS, 0)
            }
            TouchKind.UP, TouchKind.CANCEL -> mouse.mouseButtonCallback(WINDOW, MouseButtons.LEFT, KeyAction.RELEASE, 0)
            TouchKind.MOVE -> Unit
        }
    }

    private fun padFor(deviceId: Int): Pad? {
        val slot = slotOf(deviceId).takeIf { it >= 0 } ?: connect(deviceId, UNNAMED)
        return if (slot >= 0) pads[slot] else null
    }

    private fun connect(deviceId: Int, name: String): Int {
        val existing = slotOf(deviceId)
        if (existing >= 0) {
            names[existing] = name
            return existing
        }
        val slot = deviceOfSlot.indexOf(NO_DEVICE)
        if (slot < 0) return -1
        deviceOfSlot[slot] = deviceId
        names[slot] = name
        pads[slot].clear()
        connectionCallback?.invoke(slot, true)
        return slot
    }

    private fun disconnect(slot: Int) {
        if (deviceOfSlot[slot] == NO_DEVICE) return
        deviceOfSlot[slot] = NO_DEVICE
        names[slot] = null
        pads[slot].clear()
        connectionCallback?.invoke(slot, false)
    }

    private fun slotOf(deviceId: Int): Int = deviceOfSlot.indexOf(deviceId)

    private fun keyId(deviceId: Int, keyCode: Int): Long = (deviceId.toLong() shl 32) or keyCode.toLong()

    private class Pad {
        val buttons = BooleanArray(GamepadConstants.BUTTON_COUNT)
        val triggerKeys = BooleanArray(2)
        val raw = FloatArray(AndroidGamepadMap.RAW_COUNT)

        fun key(keyCode: Int, down: Boolean) {
            val button = AndroidGamepadMap.button(keyCode)
            if (button >= 0) buttons[button] = down
            when (AndroidGamepadMap.triggerAxis(keyCode)) {
                GamepadConstants.AXIS_LEFT_TRIGGER -> triggerKeys[0] = down
                GamepadConstants.AXIS_RIGHT_TRIGGER -> triggerKeys[1] = down
            }
        }

        fun clear() {
            buttons.fill(false)
            triggerKeys.fill(false)
            raw.fill(0f)
        }

        fun read(axes: FloatArray, out: BooleanArray) {
            for (a in axes.indices) axes[a] = axis(a)
            for (b in out.indices) out[b] = isDown(b)
        }

        private fun axis(a: Int): Float = when (a) {
            GamepadConstants.AXIS_LEFT_X -> raw[AndroidGamepadMap.RAW_LEFT_X]
            GamepadConstants.AXIS_LEFT_Y -> raw[AndroidGamepadMap.RAW_LEFT_Y]
            GamepadConstants.AXIS_RIGHT_X -> raw[AndroidGamepadMap.RAW_RIGHT_X]
            GamepadConstants.AXIS_RIGHT_Y -> raw[AndroidGamepadMap.RAW_RIGHT_Y]
            GamepadConstants.AXIS_LEFT_TRIGGER -> trigger(raw[AndroidGamepadMap.RAW_LEFT_TRIGGER], triggerKeys[0])
            GamepadConstants.AXIS_RIGHT_TRIGGER -> trigger(raw[AndroidGamepadMap.RAW_RIGHT_TRIGGER], triggerKeys[1])
            else -> 0f
        }

        private fun trigger(analog: Float, key: Boolean): Float = if (key) 1f else AndroidGamepadMap.engineTrigger(analog)

        private fun isDown(b: Int): Boolean {
            if (b >= buttons.size) return false
            val hatX = raw[AndroidGamepadMap.RAW_HAT_X]
            val hatY = raw[AndroidGamepadMap.RAW_HAT_Y]
            val threshold = AndroidGamepadMap.HAT_THRESHOLD
            return buttons[b] || when (b) {
                GamepadConstants.BUTTON_DPAD_UP -> hatY < -threshold
                GamepadConstants.BUTTON_DPAD_DOWN -> hatY > threshold
                GamepadConstants.BUTTON_DPAD_LEFT -> hatX < -threshold
                GamepadConstants.BUTTON_DPAD_RIGHT -> hatX > threshold
                else -> false
            }
        }
    }

    companion object {
        const val MAX_PADS = 16

        const val MAX_QUEUED = 1024

        const val UNNAMED = "Gamepad"
        private const val NO_DEVICE = Int.MIN_VALUE
        private const val TOUCH_ID = Long.MIN_VALUE
        private const val WINDOW = 0L
    }
}
