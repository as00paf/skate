package com.pafoid.skate.engine.input

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** [ActionInputReader] reads [ScriptedActions] as one more source of each action. */
class ScriptedActionReaderTest {

    private class NoDevices : RawInput {
        val keys = mutableSetOf<Int>()
        override fun isKeyDown(key: Int) = key in keys
        override fun wasKeyPressed(key: Int) = key in keys
        override fun isMouseButtonDown(button: Int) = false
        override fun wasMouseButtonPressed(button: Int) = false
        override fun mouseX() = 0f
        override fun mouseY() = 0f
        override fun mouseDeltaX() = 0f
        override fun mouseDeltaY() = 0f
        override fun scrollY() = 0f
        override fun isGamepadConnected(pad: Int) = false
        override fun gamepadAxis(axis: Int, pad: Int) = 0f
        override fun isGamepadButtonDown(button: Int, pad: Int) = false
        override fun wasGamepadButtonPressed(button: Int, pad: Int) = false
    }

    private val raw = NoDevices()
    private val scripted = ScriptedActions()
    private val map = ActionMap()
        .define(ActionDefinition("Jump", InputContext.GAMEPLAY, "Test", defaults = listOf(ActionBinding.Key(Keys.SPACE))))
        .define(ActionDefinition("Steer", InputContext.GAMEPLAY, "Test", kind = ActionKind.AXIS,
            defaults = listOf(ActionBinding.Key(Keys.A, -1f), ActionBinding.Key(Keys.D, 1f))))
        .define(ActionDefinition("Drive", InputContext("vehicle"), "Test"))

    @Test
    fun Reader_ScriptedValueIsReadLikeABinding() {
        val reader = ActionInputReader(raw, map, scripted = scripted)
        scripted.set("Steer", -0.5f)
        assertEquals(-0.5f, reader.actionValue("Steer"))
        assertTrue(reader.isActionDown("Steer"), "0.5 reaches the press threshold, as a stick would")
        scripted.set("Steer", 0.3f)
        assertFalse(reader.isActionDown("Steer"))
    }

    @Test
    fun Reader_LargerMagnitudeWinsBetweenDeviceAndScript() {
        val reader = ActionInputReader(raw, map, scripted = scripted)
        scripted.set("Steer", 0.4f)
        raw.keys.add(Keys.A)
        assertEquals(-1f, reader.actionValue("Steer"))
        raw.keys.clear()
        assertEquals(0.4f, reader.actionValue("Steer"))
    }

    @Test
    fun Reader_ScriptedTapIsOnePress() {
        val reader = ActionInputReader(raw, map, scripted = scripted)
        val player = InputTimelinePlayer(InputTimeline.parse("""{"frame": 1, "action": "Jump", "tap": true}"""), scripted)
        val presses = ArrayList<Int>()
        repeat(4) { f ->
            player.step(1f / 60f)
            reader.update()
            if (reader.wasActionPressed("Jump")) presses.add(f)
        }
        assertEquals(listOf(1), presses)
    }

    @Test
    fun Reader_ScriptedActionInAnInactiveContextIsIgnored() {
        val reader = ActionInputReader(raw, map, scripted = scripted)
        scripted.set("Drive", 1f)
        assertFalse(reader.isActionDown("Drive"))
        assertEquals(0f, reader.actionValue("Drive"))
        val handle = reader.contexts.push(InputContext("vehicle"))
        assertTrue(reader.isActionDown("Drive"))
        reader.contexts.pop(handle)
        assertFalse(reader.isActionDown("Drive"))
    }

    @Test
    fun Reader_ScriptedValueIsHeldWhateverTheScheme() {
        val reader = ActionInputReader(raw, map, schemes = InputSchemeTracker(), scripted = scripted)
        reader.wasActionPressed("Jump")
        reader.update() // the first update sees the map as changed, which never reports a press
        scripted.set("Jump", 1f)
        reader.update()
        assertTrue(reader.isActionDown("Jump"))
        assertTrue(reader.wasActionPressed("Jump"))
    }

    @Test
    fun Reader_UnknownScriptedActionReadsZero() {
        val reader = ActionInputReader(raw, map, scripted = scripted)
        scripted.set("Nope", 1f)
        assertEquals(0f, reader.actionValue("Nope"))
        assertFalse(reader.isActionDown("Nope"))
    }
}
