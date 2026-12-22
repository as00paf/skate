package com.pafoid.skate.editor.settings

import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.ui.menus.SettingsMenuBuilder
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempFile
class ShowTooltipsMenuTest {
    private val file: File = createTempFile("editor", ".config").toFile().also { it.delete() }
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }
    private val events = EventSystem()

    private fun manager() =
        EditorSettingsManager(Serializer(), events, logger, mockk<StringManager>(relaxed = true), file)

    @AfterEach
    fun cleanup() {
        Tooltips.enabled = { true }
        file.delete()
    }

    @Test
    fun ShowTooltips_MenuItemTurnsEveryExplanationOffAndOn() {
        val settings = manager().apply { loadSettings() }
        Tooltips.enabled = { settings.editorSettings.showTooltips }
        val menu = SettingsMenuBuilder(mockk(relaxed = true), settings)
        assertTrue(requireNotNull(menu.action("show_tooltips")).checked)

        requireNotNull(menu.action("show_tooltips")).run()
        assertFalse(settings.editorSettings.showTooltips)
        assertFalse(requireNotNull(menu.action("show_tooltips")).checked)
        assertFalse(Tooltips.shows(Tooltips.Kind.HELP))
        assertFalse(Tooltips.shows(Tooltips.PROPERTY_KIND))
        assertTrue(Tooltips.shows(Tooltips.Kind.ALWAYS), "data and errors stay")

        requireNotNull(menu.action("show_tooltips")).run()
        assertTrue(Tooltips.shows(Tooltips.Kind.HELP))
        assertTrue(Tooltips.shows(Tooltips.PROPERTY_KIND))
    }

    @Test
    fun ShowTooltips_OffSurvivesARestart() {
        val settings = manager().apply { loadSettings() }
        requireNotNull(SettingsMenuBuilder(mockk(relaxed = true), settings).action("show_tooltips")).run()
        assertFalse(manager().apply { loadSettings() }.editorSettings.showTooltips)
    }
}
