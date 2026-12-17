package com.pafoid.skate.engine.input

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class InputSchemeTest {

    private val raw = FakeRawInput()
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
        raw.keys.clear(); raw.buttons.add(0); reader.update()
        assertEquals(InputScheme.GAMEPAD, tracker.active)
        raw.buttons.clear(); raw.keys.add(Keys.W); reader.update()
        assertEquals(InputScheme.KEYBOARD_MOUSE, tracker.active)
    }

    @Test
    fun InputScheme_OnlyTheActiveSchemeDrivesActions() {
        raw.buttons.add(0); reader.update()
        raw.keys.add(Keys.SPACE)
        assertTrue(reader.isActionDown("jump"))
        raw.buttons.clear()
        // The pad was used last, so the held key is ignored.
        assertFalse(reader.isActionDown("jump"))
        raw.buttons.add(0)
        tracker.mode = InputSchemeMode.GAMEPAD
        raw.buttons.clear()
        assertFalse(reader.isActionDown("jump"))
        raw.buttons.add(0)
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
        raw.buttons.add(0); reader.update()
        assertEquals(InputScheme.GAMEPAD, tracker.active)
        assertTrue(reader.wasActionPressed("jump"), "A, the first pad input, jumps (INP-21)")
        raw.buttons.clear(); reader.update()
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
        raw.keys.add(Keys.SPACE); raw.buttons.add(0); reader.update()
        reader.wasActionPressed("jump")
        reader.update()
        tracker.mode = InputSchemeMode.GAMEPAD; reader.update()
        assertFalse(reader.wasActionPressed("jump"), "A was already held before the switch")
    }

    @Test
    fun InputScheme_ABindingChangeStillNeedsANewPress() {
        raw.buttons.add(0); reader.update()
        reader.wasActionPressed("jump")
        raw.buttons.clear(); raw.buttons.add(1); reader.update()
        assertFalse(reader.wasActionPressed("jump"), "B is not bound yet")
        reader.actions.rebind("jump", 1, ActionBinding.GamepadButton(1))
        reader.update()
        assertFalse(reader.wasActionPressed("jump"), "B held across the rebind stays held, not pressed")
    }
}
