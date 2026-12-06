package com.pafoid.skate.engine.input.listeners

object GamepadConstants {
    // Standard Gamepad Mapping (Xbox/PS)
    const val AXIS_LEFT_X = 0
    const val AXIS_LEFT_Y = 1
    const val AXIS_RIGHT_X = 2
    const val AXIS_RIGHT_Y = 3
    const val AXIS_LEFT_TRIGGER = 4
    const val AXIS_RIGHT_TRIGGER = 5

    const val BUTTON_A = 0
    const val BUTTON_B = 1
    const val BUTTON_X = 2
    const val BUTTON_Y = 3
    const val BUTTON_LB = 4
    const val BUTTON_RB = 5
    const val BUTTON_BACK = 6
    const val BUTTON_START = 7
    const val BUTTON_LS = 8
    const val BUTTON_RS = 9
    const val BUTTON_DPAD_UP = 10
    const val BUTTON_DPAD_RIGHT = 11
    const val BUTTON_DPAD_DOWN = 12
    const val BUTTON_DPAD_LEFT = 13
    /** Guide / home / PS button: last, so the indices above stay those of the XInput joystick layout. */
    const val BUTTON_GUIDE = 14
    const val BUTTON_COUNT = 15
}