package com.pafoid.skate.engine.input

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class InputSchemeTest {

    private class FakeRaw : RawInput {
        val keys = mutableSetOf<Int>()
        val pads = mutableSetOf<Int>()
        val axes = FloatArray(6)
        var connected = true
        override fun isKeyDown(key: Int) = key in keys
        override fun wasKeyPressed(key: Int) = key in keys
        override fun isMouseButtonDown(button: Int) = false
        override fun wasMouseButtonPressed(button: Int) = false
        override fun mouseX() = 0f
        override fun mouseY() = 0f
        override fun mouseDeltaX() = 0f
        override fun mouseDeltaY() = 0f
        override fun scrollY() = 0f
        override fun isGamepadConnected(pad: Int) = connected
        override fun gamepadAxis(axis: Int, pad: Int) = axes[axis]
        override fun isGamepadButtonDown(button: Int, pad: Int) = button in pads
        override fun wasGamepadButtonPressed(button: Int, pad: Int) = button in pads
    }

    private val raw = FakeRaw()
    private val tracker = InputSchemeTracker()
    private val reader = ActionInputReader(
        raw,
        ActionMap().define(
            ActionDefinition(
                "jump", InputContext.GAMEPLAY, "Test",
                defaults = listOf(ActionBinding.Key(Keys.SPACE), ActionBinding.GamepadButton(0)),
            )
        ),
        schemes = tracker,
    )

    @Test
    fun InputScheme_AutoFollowsTheLastUsedDevice() {
        raw.keys.add(Keys.SPACE); reader.update()
        assertEquals(InputScheme.KEYBOARD_MOUSE, tracker.active)
        raw.keys.clear(); raw.pads.add(0); reader.update()
        assertEquals(InputScheme.GAMEPAD, tracker.active)
        raw.pads.clear(); raw.keys.add(Keys.W); reader.update()
        assertEquals(InputScheme.KEYBOARD_MOUSE, tracker.active)
    }

    @Test
    fun InputScheme_OnlyTheActiveSchemeDrivesActions() {
        raw.pads.add(0); reader.update()
        raw.keys.add(Keys.SPACE)
        assertTrue(reader.isActionDown("jump"))
        raw.pads.clear()
        // The pad was used last, so the held key is ignored.
        assertFalse(reader.isActionDown("jump"))
        raw.pads.add(0)
        tracker.mode = InputSchemeMode.GAMEPAD
        raw.pads.clear()
        assertFalse(reader.isActionDown("jump"))
        raw.pads.add(0)
        assertTrue(reader.isActionDown("jump"))
        tracker.mode = InputSchemeMode.KEYBOARD_MOUSE
        assertTrue(reader.isActionDown("jump"))
        raw.keys.clear()
        assertFalse(reader.isActionDown("jump"))
    }

    @Test
    fun InputScheme_PinnedGamepadFallsBackToKeyboardWithoutAPad() {
        tracker.mode = InputSchemeMode.GAMEPAD
        raw.connected = false
        reader.update()
        assertEquals(InputScheme.KEYBOARD_MOUSE, tracker.active)
        raw.keys.add(Keys.SPACE)
        assertTrue(reader.isActionDown("jump"))
    }

    @Test
    fun InputScheme_StickNoiseBelowThresholdDoesNotSwitch() {
        raw.keys.add(Keys.SPACE); reader.update()
        raw.keys.clear(); raw.axes[0] = 0.1f; reader.update()
        assertEquals(InputScheme.KEYBOARD_MOUSE, tracker.active)
    }

    @Test
    fun InputScheme_ThePressThatSwitchesDeviceCounts() {
        raw.keys.add(Keys.SPACE); reader.update()
        assertFalse(reader.wasActionPressed("jump"))
        raw.keys.clear(); reader.update()
        raw.pads.add(0); reader.update()
        assertEquals(InputScheme.GAMEPAD, tracker.active)
        assertTrue(reader.wasActionPressed("jump"), "A, the first pad input, jumps (INP-21)")
        raw.pads.clear(); reader.update()
        raw.keys.add(Keys.SPACE); reader.update()
        assertEquals(InputScheme.KEYBOARD_MOUSE, tracker.active)
        assertTrue(reader.wasActionPressed("jump"), "Space, the first key after the pad, jumps")
        reader.update()
        assertFalse(reader.wasActionPressed("jump"), "held: one press only")
    }

    @Test
    fun InputScheme_AKeyHeldThroughThePadsTurnIsNotAPressOnReturn() {
        raw.keys.add(Keys.SPACE); reader.update()
        reader.wasActionPressed("jump")
        tracker.mode = InputSchemeMode.GAMEPAD; reader.update()
        assertFalse(reader.wasActionPressed("jump"), "the pad is idle")
        tracker.mode = InputSchemeMode.KEYBOARD_MOUSE; reader.update()
        assertFalse(reader.wasActionPressed("jump"), "Space was held all along")
    }

    @Test
    fun InputScheme_PinningTheOtherDeviceWhileItsButtonIsHeldIsNotAPress() {
        raw.keys.add(Keys.SPACE); raw.pads.add(0); reader.update()
        reader.wasActionPressed("jump")
        reader.update()
        tracker.mode = InputSchemeMode.GAMEPAD; reader.update()
        assertFalse(reader.wasActionPressed("jump"), "A was already held before the switch")
    }

    @Test
    fun InputScheme_ABindingChangeStillNeedsANewPress() {
        raw.pads.add(0); reader.update()
        reader.wasActionPressed("jump")
        raw.pads.clear(); raw.pads.add(1); reader.update()
        assertFalse(reader.wasActionPressed("jump"), "B is not bound yet")
        reader.actions.rebind("jump", 1, ActionBinding.GamepadButton(1))
        reader.update()
        assertFalse(reader.wasActionPressed("jump"), "B held across the rebind stays held, not pressed")
    }
}
