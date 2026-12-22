package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.input.ActionBinding
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class PackedGameSettingsTest {
    @TempDir
    lateinit var dir: File

    private val logger = LoggerService()
    private val packed = """{"locale":"fr","graphicsBackend":"VULKAN"}"""

    @Test
    fun GameSettingsStore_PackedDefaultsApplyUntilThePlayerChangesSomething() {
        val file = gameSettingsFileIn(dir)
        val store = GameSettingsStore(file, logger, packed)

        assertEquals("fr", store.settings.locale)
        assertFalse(file.exists(), "the first start writes nothing next to the jar")

        store.update { it.copy(locale = "en") }
        assertTrue(file.isFile)
        val next = GameSettingsStore(file, logger, packed)
        assertEquals("en", next.settings.locale, "the player's file wins over the packed defaults")
        assertEquals("VULKAN", next.settings.graphicsBackend?.toString())
    }

    @Test
    fun GameSettings_AnExportKeepsThePlayersBindings_NotThoseTriedInTheEditor() {
        val editor = GameSettings(bindings = mapOf("jump" to listOf(ActionBinding.Key(70))))
        val player = GameSettings(bindings = mapOf("fire" to listOf(ActionBinding.GamepadButton(2))))
        assertEquals(emptyMap<String, Any>(), GameSettings().withEditorChoices(editor, listOf("en"), "en").bindings)
        assertEquals(player.bindings, player.withEditorChoices(editor, listOf("en"), "en").bindings)
    }

    @Test
    fun GameSettingsStore_UnreadablePackedDefaultsFallBackToTheBuiltInOnes() {
        val store = GameSettingsStore(gameSettingsFileIn(dir), logger, "not json")
        assertEquals(GameSettings(), store.settings)
        assertEquals(LoggerService.LogLevel.ERROR, logger.logs.single().level)
    }
}
