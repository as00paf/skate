package com.pafoid.skate.android.input

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import com.pafoid.skate.engine.input.listeners.GamepadConstants

/**
 * Android's gamepad codes in the engine's standard layout ([GamepadConstants]). Pure: it reads only the `android.view`
 * constants, which the compiler inlines, so the JVM unit tests run it.
 *
 * Android reports the standard pad (`InputDevice.SOURCE_GAMEPAD`) as key codes for the buttons and motion axes for the
 * sticks, triggers and hat. Some pads send the D-pad as keys, others as the hat; some send the triggers as keys only.
 */
object AndroidGamepadMap {
    /** Raw axes read from a motion event, in this order ([readAxes]). */
    const val RAW_LEFT_X = 0
    const val RAW_LEFT_Y = 1
    const val RAW_RIGHT_X = 2
    const val RAW_RIGHT_Y = 3
    const val RAW_LEFT_TRIGGER = 4
    const val RAW_RIGHT_TRIGGER = 5
    const val RAW_HAT_X = 6
    const val RAW_HAT_Y = 7
    const val RAW_COUNT = 8

    /** A hat value past this presses its D-pad direction. */
    const val HAT_THRESHOLD = 0.5f

    /** Engine button for Android [keyCode], or -1 (the trigger keys are axes: [triggerAxis]). */
    fun button(keyCode: Int): Int = when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A -> GamepadConstants.BUTTON_A
        KeyEvent.KEYCODE_BUTTON_B -> GamepadConstants.BUTTON_B
        KeyEvent.KEYCODE_BUTTON_X -> GamepadConstants.BUTTON_X
        KeyEvent.KEYCODE_BUTTON_Y -> GamepadConstants.BUTTON_Y
        KeyEvent.KEYCODE_BUTTON_L1 -> GamepadConstants.BUTTON_LB
        KeyEvent.KEYCODE_BUTTON_R1 -> GamepadConstants.BUTTON_RB
        KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BACK -> GamepadConstants.BUTTON_BACK
        KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU -> GamepadConstants.BUTTON_START
        KeyEvent.KEYCODE_BUTTON_THUMBL -> GamepadConstants.BUTTON_LS
        KeyEvent.KEYCODE_BUTTON_THUMBR -> GamepadConstants.BUTTON_RS
        KeyEvent.KEYCODE_DPAD_UP -> GamepadConstants.BUTTON_DPAD_UP
        KeyEvent.KEYCODE_DPAD_RIGHT -> GamepadConstants.BUTTON_DPAD_RIGHT
        KeyEvent.KEYCODE_DPAD_DOWN -> GamepadConstants.BUTTON_DPAD_DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> GamepadConstants.BUTTON_DPAD_LEFT
        KeyEvent.KEYCODE_BUTTON_MODE -> GamepadConstants.BUTTON_GUIDE
        else -> -1
    }

    /** Engine trigger axis a trigger key drives, or -1. */
    fun triggerAxis(keyCode: Int): Int = when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_L2 -> GamepadConstants.AXIS_LEFT_TRIGGER
        KeyEvent.KEYCODE_BUTTON_R2 -> GamepadConstants.AXIS_RIGHT_TRIGGER
        else -> -1
    }

    /** True for a key code a gamepad sends: the player takes it instead of the system. */
    fun isGamepadKey(keyCode: Int): Boolean =
        button(keyCode) >= 0 || triggerAxis(keyCode) >= 0

    /** A gamepad or joystick device, from its `InputDevice.getSources()`. */
    fun isGamepad(sources: Int): Boolean =
        sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
            sources and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK

    /**
     * Fills [out] ([RAW_COUNT] long) from a motion event's axis values ([axisValue]: `MotionEvent.getAxisValue`).
     * The triggers are the larger of the trigger axis and its fallback (brake for left, gas for right).
     */
    inline fun readAxes(out: FloatArray, axisValue: (Int) -> Float) {
        out[RAW_LEFT_X] = axisValue(MotionEvent.AXIS_X)
        out[RAW_LEFT_Y] = axisValue(MotionEvent.AXIS_Y)
        out[RAW_RIGHT_X] = axisValue(MotionEvent.AXIS_Z)
        out[RAW_RIGHT_Y] = axisValue(MotionEvent.AXIS_RZ)
        out[RAW_LEFT_TRIGGER] = maxOf(axisValue(MotionEvent.AXIS_LTRIGGER), axisValue(MotionEvent.AXIS_BRAKE))
        out[RAW_RIGHT_TRIGGER] = maxOf(axisValue(MotionEvent.AXIS_RTRIGGER), axisValue(MotionEvent.AXIS_GAS))
        out[RAW_HAT_X] = axisValue(MotionEvent.AXIS_HAT_X)
        out[RAW_HAT_Y] = axisValue(MotionEvent.AXIS_HAT_Y)
    }

    /** A trigger's 0..1 (Android) as the engine reads it: -1 released to 1 fully pressed, as GLFW gives it. */
    fun engineTrigger(value: Float): Float = value.coerceIn(0f, 1f) * 2f - 1f
}
