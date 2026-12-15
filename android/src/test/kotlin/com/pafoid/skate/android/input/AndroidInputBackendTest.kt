package com.pafoid.skate.android.input

import android.view.KeyEvent
import com.pafoid.skate.android.input.AndroidGamepadMap.RAW_COUNT
import com.pafoid.skate.android.input.AndroidGamepadMap.RAW_HAT_X
import com.pafoid.skate.android.input.AndroidGamepadMap.RAW_HAT_Y
import com.pafoid.skate.android.input.AndroidGamepadMap.RAW_LEFT_TRIGGER
import com.pafoid.skate.android.input.AndroidGamepadMap.RAW_LEFT_X
import com.pafoid.skate.android.input.AndroidGamepadMap.RAW_RIGHT_TRIGGER
import com.pafoid.skate.android.input.AndroidGamepadMap.RAW_RIGHT_Y
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.ViewRect
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Android events through the backend into the engine's gamepad and pointer state, as a frame reads them. */
class AndroidInputBackendTest {
    private val state = AndroidInputState()
    private val input = InputProvider(LoggerService(), AndroidInputBackend(state)).also {
        it.attach()
        it.initializeGamepad()
    }

    /** One engine frame's input: the queued events applied, then read by the next frame's edges. */
    private fun frame() {
        input.endFrame()
        input.refreshGamepadState()
    }

    private fun axes(vararg values: Pair<Int, Float>) = FloatArray(RAW_COUNT).also { raw -> values.forEach { (i, v) -> raw[i] = v } }

    @Test
    fun keyEvents_pressAndReleaseTheEngineButtons() {
        state.deviceAdded(7, "Xbox Wireless Controller")
        state.key(7, KeyEvent.KEYCODE_BUTTON_A, down = true)
        frame()
        assertEquals("the pad's name", "Xbox Wireless Controller", state.name(0))
        assertTrue(input.buttonPressed(0, GamepadConstants.BUTTON_A))
        assertTrue(input.buttonBeginPress(0, GamepadConstants.BUTTON_A))

        state.key(7, KeyEvent.KEYCODE_BUTTON_A, down = false)
        frame()
        assertFalse(input.buttonPressed(0, GamepadConstants.BUTTON_A))
    }

    @Test
    fun motionEvents_driveSticksTriggersAndTheHatDpad() {
        state.deviceAdded(7, "Pad")
        state.motion(7, axes(RAW_LEFT_X to -0.5f, RAW_RIGHT_Y to 0.75f, RAW_RIGHT_TRIGGER to 1f, RAW_HAT_X to 1f, RAW_HAT_Y to -1f))
        frame()
        assertEquals(-0.5f, input.getAxis(0, GamepadConstants.AXIS_LEFT_X), 0f)
        assertEquals(0.75f, input.getAxis(0, GamepadConstants.AXIS_RIGHT_Y), 0f)
        assertEquals("released trigger", -1f, input.getAxis(0, GamepadConstants.AXIS_LEFT_TRIGGER), 0f)
        assertEquals(1f, input.getAxis(0, GamepadConstants.AXIS_RIGHT_TRIGGER), 0f)
        assertTrue(input.buttonPressed(0, GamepadConstants.BUTTON_DPAD_RIGHT))
        assertTrue(input.buttonPressed(0, GamepadConstants.BUTTON_DPAD_UP))
        assertFalse(input.buttonPressed(0, GamepadConstants.BUTTON_DPAD_LEFT))
    }

    @Test
    fun triggerKeys_pressTheTriggerAxisFully() {
        state.deviceAdded(7, "Pad")
        state.key(7, KeyEvent.KEYCODE_BUTTON_L2, down = true)
        frame()
        assertEquals(1f, input.getAxis(0, GamepadConstants.AXIS_LEFT_TRIGGER), 0f)
        state.key(7, KeyEvent.KEYCODE_BUTTON_L2, down = false)
        state.motion(7, axes(RAW_LEFT_TRIGGER to 0.5f))
        frame()
        assertEquals("the analog value again", 0f, input.getAxis(0, GamepadConstants.AXIS_LEFT_TRIGGER), 0f)
    }

    @Test
    fun aTapWithinOneFrame_stillReadsAsAPress() {
        state.deviceAdded(7, "Pad")
        state.key(7, KeyEvent.KEYCODE_BUTTON_B, down = true)
        state.key(7, KeyEvent.KEYCODE_BUTTON_B, down = false)
        frame()
        assertTrue(input.buttonBeginPress(0, GamepadConstants.BUTTON_B))
        frame()
        assertFalse("released the frame after", input.buttonPressed(0, GamepadConstants.BUTTON_B))
    }

    @Test
    fun hotPlug_takesTheFirstFreeSlot_andKeepsItUntilUnplugged() {
        val connected = mutableListOf<Pair<Int, Boolean>>()
        input.gamepadListener.registry.addListener { connected += it.jid to it.connected }
        state.deviceAdded(10, "First")
        state.deviceAdded(11, "Second")
        frame()
        assertEquals(listOf(0 to true, 1 to true), connected)

        state.key(11, KeyEvent.KEYCODE_BUTTON_X, down = true)
        state.deviceRemoved(10)
        frame()
        assertFalse(input.isJoystickPresent(0))
        assertTrue("the second pad keeps its slot", input.buttonPressed(1, GamepadConstants.BUTTON_X))
        assertEquals(1, input.joystickForPad(0))

        state.deviceAdded(12, "Third")
        state.deviceRemoved(11)
        frame()
        assertEquals(listOf(0 to true, 1 to true, 0 to false, 0 to true, 1 to false), connected)
        assertFalse("an unplugged pad's buttons clear", input.buttonPressed(1, GamepadConstants.BUTTON_X))
        assertEquals(12, state.deviceId(0))
        assertNull(state.deviceId(1))
    }

    @Test
    fun inputFromAnUnannouncedPad_connectsIt() {
        state.key(3, KeyEvent.KEYCODE_BUTTON_Y, down = true)
        frame()
        assertEquals(AndroidInputState.UNNAMED, state.name(0))
        assertTrue(input.buttonPressed(0, GamepadConstants.BUTTON_Y))
    }

    @Test
    fun detach_dropsTheEnginesCallbackFromTheSharedState_butKeepsANewerEngines() {
        assertTrue("the engine listens for pads", state.connectionCallback != null)
        (input.backend as AndroidInputBackend).detach()
        assertNull("the closed engine is not reachable from the shared state", state.connectionCallback)

        val next = InputProvider(LoggerService(), AndroidInputBackend(state)).also { it.initializeGamepad() }
        val newer = state.connectionCallback
        assertTrue(newer != null)
        (input.backend as AndroidInputBackend).detach()
        assertTrue("an older engine's detach leaves the newer one's callback", state.connectionCallback === newer)
        (next.backend as AndroidInputBackend).detach()
        assertNull(state.connectionCallback)
    }

    @Test
    fun reset_forgetsEveryPad() {
        state.deviceAdded(7, "Pad")
        frame()
        state.reset()
        frame()
        assertFalse(input.isJoystickPresent(0))
    }

    @Test
    fun touch_isTheLeftMouseButtonAtTheFingersPosition() {
        input.mouseListener.setViewRect(ViewRect(0f, 0f, 1000f, 500f))
        state.touch(TouchKind.DOWN, 100f, 50f)
        frame()
        assertTrue(input.leftMouseButtonBeginPress())
        assertEquals(100f, input.getMouseViewPos().x, 0f)
        assertEquals("a new touch is no drag", 0f, input.getMouseDx(), 0f)

        state.touch(TouchKind.MOVE, 120f, 50f)
        state.touch(TouchKind.MOVE, 150f, 60f)
        frame()
        assertTrue(input.isLeftMouseButtonDown())
        assertEquals(150f, input.getMouseViewPos().x, 0f)
        assertEquals(50f, input.getMouseDx(), 0f)

        state.touch(TouchKind.UP, 150f, 60f)
        frame()
        assertFalse(input.isLeftMouseButtonDown())
    }

    @Test
    fun aTapWithinOneFrame_isAClickThatFrame() {
        state.touch(TouchKind.DOWN, 10f, 10f)
        state.touch(TouchKind.UP, 10f, 10f)
        frame()
        assertTrue(input.leftMouseButtonBeginPress())
        frame()
        assertFalse(input.isLeftMouseButtonDown())
    }

    @Test
    fun theBackendHasNoCursor_andReadsEveryPadThroughTheStandardLayout() {
        val backend = AndroidInputBackend(state)
        assertFalse(backend.setCursorMode(com.pafoid.skate.engine.input.CursorMode.CAPTURED))
        assertNull(backend.joystickAxes(0))
        assertNull(backend.joystickButtons(0))
        assertEquals(AndroidInputState.MAX_PADS, backend.joystickSlots)
        assertTrue(backend.rumble.supported)
    }
}
