package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.strings.StringTables
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties

class BindingNamesTest {
    private val en = StringTables.read(File(Assets.Strings.GAME_STRINGS, "bindings.properties"))
    private val fr = StringTables.read(File(Assets.Strings.GAME_STRINGS, "bindings_fr.properties"))
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }

    private fun constants(owner: Any, prefix: String = ""): Map<String, Int> =
        owner::class.java.declaredFields
            .filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType && it.name.startsWith(prefix) }
            .associate { it.name to it.getInt(null) }

    private fun names(table: Properties): Set<String> =
        table.stringPropertyNames().filterTo(HashSet()) { it.startsWith(BindingNames.PREFIX) }

    @Test
    fun bothTablesDefineExactlyTheKeysOfTheNameTable() {
        val expected = BindingNames.allKeys()
        assertEquals(expected, names(en), "English bindings table")
        assertEquals(expected, names(fr), "French bindings table")
        expected.forEach { assertTrue(en.getProperty(it).isNotBlank() && fr.getProperty(it).isNotBlank(), it) }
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
