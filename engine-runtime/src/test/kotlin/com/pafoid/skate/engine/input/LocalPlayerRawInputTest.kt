package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LocalPlayerRawInputTest {
    private val backend = FakeInputBackend()
    private val input = InputProvider(mockk<LoggerService>(relaxed = true), backend).also {
        it.attach()
        it.initializeGamepad()
    }
    private val first = FakeInputBackend.Pad("First")
    private val second = FakeInputBackend.Pad("Second")
    private val p0 = ProviderRawInput(input, player = 0)
    private val p1 = ProviderRawInput(input, player = 1)

    private fun frame() = input.refreshGamepadState()

    @Test
    fun PlayerInput_EachPlayerReadsOnlyTheirPad() {
        backend.plug(2, first); backend.plug(0, second)
        first.axes[GamepadConstants.AXIS_LEFT_X] = -1f
        second.buttons[GamepadConstants.BUTTON_A] = true
        frame()
        assertEquals(-1f, p0.gamepadAxis(GamepadConstants.AXIS_LEFT_X))
        assertFalse(p0.isGamepadButtonDown(GamepadConstants.BUTTON_A))
        assertEquals(0f, p1.gamepadAxis(GamepadConstants.AXIS_LEFT_X))
        assertTrue(p1.isGamepadButtonDown(GamepadConstants.BUTTON_A))
        assertTrue(p1.wasGamepadButtonPressed(GamepadConstants.BUTTON_A))
        assertTrue(p1.isGamepadConnected(pad = 3), "the pad argument is ignored")
    }

    @Test
    fun PlayerInput_KeyboardAndMouseBelongToNoPlayer() {
        backend.plug(0, first)
        frame()
        backend.keys.orFail().keyCallback(0L, Keys.W, 0, KeyAction.PRESS, 0)
        backend.mouse.orFail().mouseButtonCallback(0L, MouseButtons.LEFT, KeyAction.PRESS, 0)
        assertTrue(input.isKeyPressed(Keys.W))
        assertFalse(p0.isKeyDown(Keys.W) || p0.wasKeyPressed(Keys.W))
        assertFalse(p0.isMouseButtonDown(MouseButtons.LEFT) || p0.wasMouseButtonPressed(MouseButtons.LEFT))
        assertEquals(0f, p0.mouseDeltaX() + p0.mouseDeltaY() + p0.scrollY())
    }

    @Test
    fun PlayerInput_UnpluggedPlayerIsNeutral_OtherPlayerKeepsReading() {
        backend.plug(0, first); backend.plug(1, second)
        first.buttons[GamepadConstants.BUTTON_A] = true
        second.axes[GamepadConstants.AXIS_LEFT_Y] = 0.5f
        frame()
        backend.unplug(0)
        frame()
        assertFalse(p0.isGamepadConnected())
        assertFalse(p0.isGamepadButtonDown(GamepadConstants.BUTTON_A))
        assertEquals(0.5f, p1.gamepadAxis(GamepadConstants.AXIS_LEFT_Y))
    }

    @Test
    fun ProviderRawInput_SinglePlayerPadFollowsTheSlots() {
        val single = ProviderRawInput(input)
        backend.plug(0, first); backend.plug(1, second)
        second.axes[GamepadConstants.AXIS_LEFT_X] = 0.25f
        frame()
        assertEquals(0f, single.gamepadAxis(GamepadConstants.AXIS_LEFT_X))
        assertEquals(0.25f, single.gamepadAxis(GamepadConstants.AXIS_LEFT_X, pad = 1))
        backend.unplug(0)
        frame()
        assertEquals(0.25f, single.gamepadAxis(GamepadConstants.AXIS_LEFT_X), "pad 0 falls back to the remaining pad")
    }
}
