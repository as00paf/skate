package com.pafoid.skate.android.input

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidGamepadMapTest {
    @Test
    fun button_mapsTheStandardPadKeys_toTheEngineLayout() {
        val expected = mapOf(
            KeyEvent.KEYCODE_BUTTON_A to GamepadConstants.BUTTON_A,
            KeyEvent.KEYCODE_BUTTON_B to GamepadConstants.BUTTON_B,
            KeyEvent.KEYCODE_BUTTON_X to GamepadConstants.BUTTON_X,
            KeyEvent.KEYCODE_BUTTON_Y to GamepadConstants.BUTTON_Y,
            KeyEvent.KEYCODE_BUTTON_L1 to GamepadConstants.BUTTON_LB,
            KeyEvent.KEYCODE_BUTTON_R1 to GamepadConstants.BUTTON_RB,
            KeyEvent.KEYCODE_BUTTON_SELECT to GamepadConstants.BUTTON_BACK,
            KeyEvent.KEYCODE_BUTTON_START to GamepadConstants.BUTTON_START,
            KeyEvent.KEYCODE_BUTTON_THUMBL to GamepadConstants.BUTTON_LS,
            KeyEvent.KEYCODE_BUTTON_THUMBR to GamepadConstants.BUTTON_RS,
            KeyEvent.KEYCODE_DPAD_UP to GamepadConstants.BUTTON_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_RIGHT to GamepadConstants.BUTTON_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_DOWN to GamepadConstants.BUTTON_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT to GamepadConstants.BUTTON_DPAD_LEFT,
            KeyEvent.KEYCODE_BUTTON_MODE to GamepadConstants.BUTTON_GUIDE,
        )
        for ((key, button) in expected) assertEquals("key $key", button, AndroidGamepadMap.button(key))
        assertEquals("every engine button has a key", GamepadConstants.BUTTON_COUNT, expected.values.toSet().size)
    }

    @Test
    fun triggerKeys_areAxes_andOtherKeysAreNotThePads() {
        assertEquals(-1, AndroidGamepadMap.button(KeyEvent.KEYCODE_BUTTON_L2))
        assertEquals(GamepadConstants.AXIS_LEFT_TRIGGER, AndroidGamepadMap.triggerAxis(KeyEvent.KEYCODE_BUTTON_L2))
        assertEquals(GamepadConstants.AXIS_RIGHT_TRIGGER, AndroidGamepadMap.triggerAxis(KeyEvent.KEYCODE_BUTTON_R2))
        assertTrue(AndroidGamepadMap.isGamepadKey(KeyEvent.KEYCODE_BUTTON_R2))
        assertFalse(AndroidGamepadMap.isGamepadKey(KeyEvent.KEYCODE_VOLUME_UP))
        assertFalse(AndroidGamepadMap.isGamepadKey(KeyEvent.KEYCODE_W))
    }

    @Test
    fun isGamepad_acceptsPadsAndJoysticks_notKeyboardsOrTouch() {
        assertTrue(AndroidGamepadMap.isGamepad(InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_KEYBOARD))
        assertTrue(AndroidGamepadMap.isGamepad(InputDevice.SOURCE_JOYSTICK))
        assertFalse(AndroidGamepadMap.isGamepad(InputDevice.SOURCE_KEYBOARD))
        assertFalse(AndroidGamepadMap.isGamepad(InputDevice.SOURCE_DPAD))
        assertFalse(AndroidGamepadMap.isGamepad(InputDevice.SOURCE_TOUCHSCREEN))
    }

    @Test
    fun readAxes_takesSticksHat_andTheLargerTriggerOfEachPair() {
        val values = mapOf(
            MotionEvent.AXIS_X to 0.1f, MotionEvent.AXIS_Y to -0.2f, MotionEvent.AXIS_Z to 0.3f, MotionEvent.AXIS_RZ to 0.4f,
            MotionEvent.AXIS_LTRIGGER to 0.2f, MotionEvent.AXIS_BRAKE to 0.6f,
            MotionEvent.AXIS_RTRIGGER to 0.9f, MotionEvent.AXIS_GAS to 0.5f,
            MotionEvent.AXIS_HAT_X to -1f, MotionEvent.AXIS_HAT_Y to 1f,
        )
        val raw = FloatArray(AndroidGamepadMap.RAW_COUNT)
        AndroidGamepadMap.readAxes(raw) { values[it] ?: 0f }
        assertArrayEquals(floatArrayOf(0.1f, -0.2f, 0.3f, 0.4f, 0.6f, 0.9f, -1f, 1f), raw, 0f)
    }

    @Test
    fun engineTrigger_runsFromMinusOneReleased_toOnePressed() {
        assertEquals(-1f, AndroidGamepadMap.engineTrigger(0f), 0f)
        assertEquals(0f, AndroidGamepadMap.engineTrigger(0.5f), 0f)
        assertEquals(1f, AndroidGamepadMap.engineTrigger(1f), 0f)
        assertEquals("clamped", 1f, AndroidGamepadMap.engineTrigger(1.5f), 0f)
    }
}
