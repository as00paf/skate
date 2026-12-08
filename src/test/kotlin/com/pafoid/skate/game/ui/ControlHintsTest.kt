package com.pafoid.skate.game.ui

import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.game.input.ControlSchemes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties

/** GPL-47: hints name only the active device's controls (INP-20), and every hint exists in English and French. */
class ControlHintsTest {

    private fun strings(name: String) = Properties().apply {
        File("assets/Data/strings/game/$name").reader(Charsets.UTF_8).use { load(it) }
    }

    @Test
    fun Key_DependsOnSchemeSituationAndDevice() {
        assertEquals("hint.thps.ride.keyboard", ControlHints.key(ControlSchemes.THPS, ControlHints.Situation.ROLL, InputScheme.KEYBOARD_MOUSE, on = true))
        assertEquals("hint.session.air.gamepad", ControlHints.key(ControlSchemes.SESSION, ControlHints.Situation.AIR, InputScheme.GAMEPAD, on = true))
        assertEquals("hint.foot.gamepad", ControlHints.key(ControlSchemes.EA_SKATE, ControlHints.Situation.FOOT, InputScheme.GAMEPAD, on = true))
        assertEquals("", ControlHints.key(ControlSchemes.THPS, ControlHints.Situation.ROLL, InputScheme.GAMEPAD, on = false))
        assertEquals("", ControlHints.key(ControlSchemes.THPS, null, InputScheme.GAMEPAD, on = true))
        // GPL-72: swimming is the same in every scheme.
        assertEquals("hint.swim.keyboard", ControlHints.key(ControlSchemes.THPS, ControlHints.Situation.SWIM, InputScheme.KEYBOARD_MOUSE, on = true))
        assertEquals("hint.underwater.gamepad", ControlHints.key(ControlSchemes.SESSION, ControlHints.Situation.UNDERWATER, InputScheme.GAMEPAD, on = true))
    }

    @Test
    fun EveryHint_ExistsInEnglishAndFrench_AndNamesOneDeviceOnly() {
        val keys = ControlSchemes.all.flatMap { scheme ->
            ControlHints.Situation.entries.flatMap { situation ->
                InputScheme.entries.map { device -> ControlHints.key(scheme, situation, device, on = true) }
            }
        }.toSet()
        for (file in listOf("hud.properties", "hud_fr.properties")) {
            val table = strings(file)
            keys.forEach { key -> assertTrue(!table.getProperty(key).isNullOrBlank(), "$file: $key") }
            keys.filter { it.endsWith(".keyboard") }.forEach { key ->
                val text = table.getProperty(key)
                listOf("LT", "LB", "stick").forEach { pad -> assertFalse(Regex("\\b$pad\\b").containsMatchIn(text), "$file: $key names the pad ($pad): $text") }
            }
            keys.filter { it.endsWith(".gamepad") }.forEach { key ->
                val text = table.getProperty(key)
                listOf("Shift", "Maj", "Ctrl", "Space", "Espace").forEach { kb -> assertFalse(text.contains(kb), "$file: $key names the keyboard ($kb): $text") }
            }
        }
    }
}
