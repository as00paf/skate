package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.strings.StringTables
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.camera.CameraCycle
import com.pafoid.skate.engine.gameplay.camera.TakeControl
import com.pafoid.skate.engine.gameplay.combat.Combat
import com.pafoid.skate.engine.gameplay.interaction.Interaction
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.ui.InventoryScreen
import com.pafoid.skate.engine.ui.UiActions
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class BindingNamesTest {
    private val en = StringTables.read(File(Assets.Strings.GAME_STRINGS, "bindings.properties"))
    private val fr = StringTables.read(File(Assets.Strings.GAME_STRINGS, "bindings_fr.properties"))
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }

    private fun constants(owner: Any, prefix: String = ""): Map<String, Int> =
        owner::class.java.declaredFields
            .filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType && it.name.startsWith(prefix) }
            .associate { it.name to it.getInt(null) }

    /** Every binding the engine's built-in action sets ship with. */
    private fun defaultBindings(): List<ActionBinding> {
        val map = ActionMap()
        UiNavigationActions.register(map)
        CharacterActions.register(map)
        UiActions.bindDefaults(map)
        InventoryScreen.bindDefaults(map)
        CameraCycle.bindDefaults(map)
        TakeControl.bindDefaults(map)
        Combat.bindDefaults(map)
        Interaction.bindDefaults(map)
        return map.definitions().flatMap { it.defaults }
    }

    @Test
    fun bothTablesDefineExactlyTheKeysOfTheNameTable() {
        val expected = BindingNames.allKeys()
        assertEquals(expected, en.stringPropertyNames(), "English bindings table")
        assertEquals(expected, fr.stringPropertyNames(), "French bindings table")
        expected.forEach { assertTrue(en.getProperty(it).isNotBlank() && fr.getProperty(it).isNotBlank(), it) }
    }

    @Test
    fun everyDefaultBindingHasAnEnglishAndFrenchName() {
        val bindings = defaultBindings()
        assertTrue(bindings.size > 20, "expected the engine's default bindings, got ${bindings.size}")
        for (b in bindings) for (directional in listOf(false, true)) {
            val key = BindingNames.of(b, directional).key
            assertFalse(key.endsWith(".unknown"), "$b has no name of its own")
            assertTrue(en.containsKey(key) && fr.containsKey(key), "$b -> $key missing in a table")
        }
    }

    @Test
    fun everyKeysAndGamepadConstantHasAName() {
        val keys = constants(Keys) + ('A'..'Z').associate { "$it" to it.code } + ('0'..'9').associate { "$it" to it.code }
        keys.forEach { (name, code) -> assertTrue(code in BindingNames.namedKeys, "Keys.$name") }
        constants(GamepadConstants, "BUTTON_").filterKeys { it != "BUTTON_COUNT" }.forEach { (name, b) ->
            assertFalse(BindingNames.of(ActionBinding.GamepadButton(b)).key.endsWith(".unknown"), name)
        }
        constants(GamepadConstants, "AXIS_").forEach { (name, a) ->
            assertFalse(BindingNames.of(ActionBinding.GamepadAxis(a)).key.endsWith(".unknown"), name)
        }
        listOf(MouseButtons.LEFT, MouseButtons.RIGHT, MouseButtons.MIDDLE).forEach {
            assertFalse(BindingNames.of(ActionBinding.MouseButton(it)).key.endsWith(".unknown"))
        }
    }

    @Test
    fun namesFollowTheGameLocale() {
        val strings = StringManager(logger).apply { addStrings(Assets.Strings.GAME_STRINGS) }
        val esc = ActionBinding.Key(Keys.ESCAPE)
        val start = ActionBinding.GamepadButton(GamepadConstants.BUTTON_START)
        val up = ActionBinding.GamepadAxis(GamepadConstants.AXIS_LEFT_Y, -1f)
        assertEquals("Esc", BindingNames.text(esc, strings))
        assertEquals("Start", BindingNames.text(start, strings))
        assertEquals("Left Stick", BindingNames.text(up, strings))
        assertEquals("Left Stick Up", BindingNames.text(up, strings, directional = true))
        assertEquals("Key 999", BindingNames.text(ActionBinding.Key(999), strings))
        strings.setLocale("fr")
        assertEquals("Échap", BindingNames.text(esc, strings))
        assertEquals("Stick gauche haut", BindingNames.text(up, strings, directional = true))
        assertEquals("Touche 999", BindingNames.text(ActionBinding.Key(999), strings))
    }

    @Test
    fun directionFollowsTheSignOfTheScale() {
        assertEquals("binding.axis.left_x.pos", BindingNames.of(ActionBinding.GamepadAxis(0), true).key)
        assertEquals("binding.axis.left_x.neg", BindingNames.of(ActionBinding.GamepadAxis(0, -1f), true).key)
        assertEquals("binding.axis.lt", BindingNames.of(ActionBinding.GamepadAxis(4, -1f), true).key)
    }

    @Test
    fun englishFallbackWhenTheTablesAreNotLoaded() {
        val missing: (String) -> String? = { null }
        assertEquals("Left Shift", BindingNames.of(ActionBinding.Key(Keys.LEFT_SHIFT)).resolve(missing))
        assertEquals("Mouse Left", BindingNames.of(ActionBinding.MouseButton(0)).resolve(missing))
        assertEquals("Button 42", BindingNames.of(ActionBinding.GamepadButton(42)).resolve(missing))
        assertEquals("Mouse 12", BindingNames.of(ActionBinding.MouseButton(11)).resolve(missing))
    }
}
