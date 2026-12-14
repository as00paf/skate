package com.pafoid.skate.android.input

import android.hardware.input.InputManager
import android.os.Handler
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent

/**
 * The activity's side of the input: it turns Android's devices, key, motion and touch events (UI thread) into
 * [state] events, which the engine applies on its frame thread ([AndroidInputBackend]).
 */
class AndroidInputRouter(private val state: AndroidInputState = AndroidInput.state) : InputManager.InputDeviceListener {
    private val raw = FloatArray(AndroidGamepadMap.RAW_COUNT)
    private var touchPointer = NO_POINTER

    /** Forgets the last activity's pads, then announces the pads already connected and listens for hot-plug. */
    fun start(manager: InputManager, handler: Handler? = null) {
        state.reset()
        manager.registerInputDeviceListener(this, handler)
        for (id in manager.inputDeviceIds) onInputDeviceAdded(id)
    }

    fun stop(manager: InputManager) = manager.unregisterInputDeviceListener(this)

    override fun onInputDeviceAdded(deviceId: Int) {
        val device = InputDevice.getDevice(deviceId) ?: return
        if (AndroidGamepadMap.isGamepad(device.sources)) state.deviceAdded(deviceId, device.name ?: AndroidInputState.UNNAMED)
    }

    override fun onInputDeviceRemoved(deviceId: Int) = state.deviceRemoved(deviceId)

    /** A device that stops being a pad (a mode switch) disconnects; one that becomes a pad connects. */
    override fun onInputDeviceChanged(deviceId: Int) {
        val device = InputDevice.getDevice(deviceId)
        if (device != null && AndroidGamepadMap.isGamepad(device.sources)) {
            state.deviceAdded(deviceId, device.name ?: AndroidInputState.UNNAMED)
        } else {
            state.deviceRemoved(deviceId)
        }
    }

    /** True when the key is a pad's: the player takes it, so B is not the system's back. */
    fun onKey(event: KeyEvent): Boolean {
        if (!AndroidGamepadMap.isGamepad(event.source) || !AndroidGamepadMap.isGamepadKey(event.keyCode)) return false
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) state.key(event.deviceId, event.keyCode, true)
            KeyEvent.ACTION_UP -> state.key(event.deviceId, event.keyCode, false)
        }
        return true
    }

    /** True for a pad's sticks, triggers and hat. */
    fun onGenericMotion(event: MotionEvent): Boolean {
        if (!AndroidGamepadMap.isGamepad(event.source) || event.actionMasked != MotionEvent.ACTION_MOVE) return false
        AndroidGamepadMap.readAxes(raw) { event.getAxisValue(it) }
        state.motion(event.deviceId, raw)
        return true
    }

    /** The first finger down is the pointer, until it lifts; other fingers are ignored. */
    fun onTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchPointer = event.getPointerId(0)
                state.touch(TouchKind.DOWN, event.getX(0), event.getY(0))
            }
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(touchPointer)
                if (index >= 0) state.touch(TouchKind.MOVE, event.getX(index), event.getY(index))
            }
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                val index = event.actionIndex
                if (event.getPointerId(index) == touchPointer) {
                    touchPointer = NO_POINTER
                    state.touch(TouchKind.UP, event.getX(index), event.getY(index))
                }
            }
            MotionEvent.ACTION_CANCEL -> if (touchPointer != NO_POINTER) {
                touchPointer = NO_POINTER
                state.touch(TouchKind.CANCEL, event.getX(0), event.getY(0))
            }
        }
        return true
    }

    private companion object {
        const val NO_POINTER = -1
    }
}
