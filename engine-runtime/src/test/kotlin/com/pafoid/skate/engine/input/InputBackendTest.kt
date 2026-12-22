package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class InputBackendTest {

    private val backend = FakeInputBackend()
    private val input = InputProvider(mockk<LoggerService>(relaxed = true), backend)

    @Test
    fun Attach_HandsTheListenersToTheBackend_WhoseEventsReachTheProvider() {
        input.attach()
        backend.keys.orFail().keyCallback(0L, Keys.W, 0, KeyAction.PRESS, 0)
        backend.keys.orFail().charCallback(0L, 'é'.code)
        backend.mouse.orFail().mouseButtonCallback(0L, MouseButtons.LEFT, KeyAction.PRESS, 0)
        backend.mouse.orFail().mouseScrollCallback(0L, 0.0, 2.0)
        assertTrue(input.isKeyPressed(Keys.W))
        assertTrue(input.keyBeginPress(Keys.W))
        assertEquals("é", input.consumeTypedText())
        assertTrue(input.leftMouseButtonBeginPress())
        assertEquals(2f, input.getMouseScrollY())

        backend.keys.orFail().keyCallback(0L, Keys.W, 0, KeyAction.RELEASE, 0)
        assertFalse(input.isKeyPressed(Keys.W))
    }

    @Test
    fun MappedPad_ReadsAxesAndButtonsInTheStandardLayout_WithEdges() {
        val pad = FakeInputBackend.Pad("Xbox")
        backend.plug(1, pad)
        pad.axes[GamepadConstants.AXIS_LEFT_X] = -0.75f
        pad.buttons[GamepadConstants.BUTTON_GUIDE] = true
        input.refreshGamepadState()

        assertEquals(1, input.joystickForPad(0), "the first connected pad is pad 0")
        assertEquals(-0.75f, input.getAxis(1, GamepadConstants.AXIS_LEFT_X))
        assertTrue(input.buttonPressed(1, GamepadConstants.BUTTON_GUIDE))
        assertTrue(input.buttonBeginPress(1, GamepadConstants.BUTTON_GUIDE))
        input.refreshGamepadState()
        assertFalse(input.buttonBeginPress(1, GamepadConstants.BUTTON_GUIDE), "held, not pressed again")
        assertTrue(input.buttonPressed(1, GamepadConstants.BUTTON_GUIDE))
    }

    @Test
    fun UnmappedJoystick_ReadsItsRawAxesAndButtons() {
        backend.plug(0, FakeInputBackend.Pad("Wheel", mapped = false).apply {
            rawAxes = floatArrayOf(0.1f, 0.2f, 0.3f)
            rawButtons = booleanArrayOf(false, true)
        })
        input.refreshGamepadState()
        assertArrayEquals(floatArrayOf(0.1f, 0.2f, 0.3f), input.getAxes(0))
        assertEquals(0.3f, input.getAxis(0, 2))
        assertTrue(input.buttonPressed(0, 1))
        assertFalse(input.buttonPressed(0, 0))
    }

    @Test
    fun HotPlug_ConnectsAndDisconnects_AndClearsTheButtons() {
        input.initializeGamepad()
        val names = mutableListOf<String?>()
        input.gamepadListener.registry.addListener { if (it.connected) names += it.name }
        val pad = FakeInputBackend.Pad("DualSense").apply { buttons[GamepadConstants.BUTTON_A] = true }
        backend.plug(2, pad)
        assertTrue(input.isJoystickPresent(2), "the connection callback registers it at once")
        assertEquals(listOf<String?>("DualSense"), names)
        input.refreshGamepadState()
        assertTrue(input.buttonPressed(2, GamepadConstants.BUTTON_A))

        backend.unplug(2)
        assertFalse(input.isJoystickPresent(2))
        assertFalse(input.buttonPressed(2, GamepadConstants.BUTTON_A))
        assertNull(input.getAxes(2))
        assertEquals(-1, input.joystickForPad(0))
    }

    @Test
    fun RefreshGamepadState_DeliversTheBackendsQueuedEventsFirst() {
        input.attach()
        input.initializeGamepad()
        val pad = FakeInputBackend.Pad("Queued").apply { buttons[GamepadConstants.BUTTON_A] = true }
        backend.onPoll = {
            backend.plug(0, pad)
            backend.mouse.orFail().mouseButtonCallback(0L, MouseButtons.LEFT, KeyAction.PRESS, 0)
            backend.onPoll = {}
        }
        input.refreshGamepadState()
        assertTrue(input.buttonBeginPress(0, GamepadConstants.BUTTON_A), "the pad plugged during the poll reads this frame")
        assertTrue(input.leftMouseButtonBeginPress())
    }

    @Test
    fun NoInputBackend_HasNoMotors() {
        assertFalse(NoInputBackend.rumble.supported)
    }

    @Test
    fun CursorMode_GoesThroughTheBackend_AndDiscardsTheNextDeltaOnlyWhenApplied() {
        input.setCursorMode(CursorMode.CAPTURED)
        assertEquals(CursorMode.CAPTURED, backend.cursor)
        assertTrue(input.isCursorDisabled())
        input.setCursorMode(CursorMode.CAPTURED)
        assertEquals(1, backend.cursorSets, "an unchanged mode is not set again")

        val mouse = input.mouseListener
        mouse.mousePosCallback(0L, 10.0, 10.0)
        assertEquals(0f, mouse.dx, "the first move after the switch is no delta")

        backend.hasWindow = false
        assertEquals(CursorMode.NORMAL, input.getCursorMode())
        input.setCursorMode(CursorMode.HIDDEN)
        mouse.mousePosCallback(0L, 20.0, 10.0)
        assertEquals(10f, mouse.dx, "nothing applied, so the motion counts")
    }
}
