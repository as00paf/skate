package com.pafoid.skate.engine.gameplay.replay

import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.MouseButtons
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReaderReplayCameraInputTest {

    private class Reader : InputReader {
        val keys = HashSet<Int>()
        val mouse = HashSet<Int>()
        val axes = FloatArray(6).also {
            it[GamepadConstants.AXIS_LEFT_TRIGGER] = -1f
            it[GamepadConstants.AXIS_RIGHT_TRIGGER] = -1f
        }
        val pressedButtons = HashSet<Int>()
        val pressedActions = HashSet<String>()
        var pad = false
        var scroll = 0f

        override fun isKeyDown(key: Int) = key in keys
        override fun wasKeyPressed(key: Int) = false
        override fun isMouseButtonDown(button: Int) = button in mouse
        override fun wasMouseButtonPressed(button: Int) = false
        override fun mouseX() = 0f
        override fun mouseY() = 0f
        override fun mouseDeltaX() = 12f
        override fun mouseDeltaY() = -4f
        override fun scrollY() = scroll
        override fun isGamepadConnected(pad: Int) = this.pad
        override fun gamepadAxis(axis: Int, pad: Int) = axes[axis]
        override fun isGamepadButtonDown(button: Int, pad: Int) = false
        override fun wasGamepadButtonPressed(button: Int, pad: Int) = button in pressedButtons
        override fun actionValue(name: String) = 0f
        override fun isActionDown(name: String) = false
        override fun wasActionPressed(name: String) = name in pressedActions
        override fun isContextActive(context: InputContext) = true
    }

    private val reader = Reader()
    private val out = ReplayCameraInput()

    @Test
    fun Keyboard_FliesWithWasdQe_LooksOnlyWithTheRightButton_WheelZooms() {
        reader.keys += listOf(Keys.W, Keys.A, Keys.E, Keys.LEFT_SHIFT)
        reader.scroll = 2f

        ReaderReplayCameraInput(reader).read(out)
        assertEquals(Vector3f(-1f, 1f, 1f), out.move)
        assertTrue(out.fast)
        assertEquals(2f, out.zoom)
        assertEquals(Vector2f(), out.mouseLook)

        reader.mouse += MouseButtons.RIGHT
        ReaderReplayCameraInput(reader).read(out)
        assertEquals(Vector2f(12f, -4f), out.mouseLook)
    }

    @Test
    fun Gamepad_SticksPastTheDeadZoneTriggersAndBumpers() {
        reader.pad = true
        reader.axes[GamepadConstants.AXIS_LEFT_Y] = -1f
        reader.axes[GamepadConstants.AXIS_LEFT_X] = 0.1f
        reader.axes[GamepadConstants.AXIS_RIGHT_X] = 0.5f
        reader.axes[GamepadConstants.AXIS_RIGHT_TRIGGER] = 1f
        reader.pressedButtons += GamepadConstants.BUTTON_RB

        ReaderReplayCameraInput(reader).read(out)

        assertEquals(Vector3f(0f, 1f, 1f), out.move)
        assertEquals(Vector2f(0.5f, 0f), out.stickLook)
        assertEquals(1f, out.zoom)
    }

    @Test
    fun Actions_CycleAndToggle_BoundInGameplayWithoutTakingTheCameraSwitchKeys() {
        reader.pressedActions += ReplayActions.CYCLE
        ReaderReplayCameraInput(reader).read(out)
        assertTrue(out.cycle)
        assertFalse(out.toggle)

        val map = ActionMap()
        ReplayActions.bindDefaults(map)
        val cycle = requireNotNull(map.definition(ReplayActions.CYCLE)) { "cycle not defined" }
        assertEquals(InputContext.GAMEPLAY, cycle.context)
        assertNotNull(map.definition(ReplayActions.TOGGLE))
    }
}
