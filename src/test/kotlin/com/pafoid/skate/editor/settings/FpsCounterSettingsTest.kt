package com.pafoid.skate.editor.settings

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

/** EDT-134: the Game Viewport counter's FPS and frame-time toggles default on and survive a restart. */
class FpsCounterSettingsTest {
    private val file: File = createTempFile("editor", ".config").toFile().also { it.delete() }
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }
    private val events = EventSystem()

    private fun manager() = EditorSettingsManager(Serializer(), events, logger, mockk<StringManager>(relaxed = true), file)

    @AfterEach
    fun cleanup() {
        file.delete()
    }

    @Test
    fun FpsCounter_BothPartsAreOnByDefaultAndInAnOlderConfig() {
        val fresh = manager().apply { loadSettings() }.editorSettings
        assertTrue(fresh.showFpsCounter && fresh.showFrameTime)
        val old = Serializer().decode<EditorSettings>("""{"language":"fr"}""")
        assertTrue(old.showFpsCounter && old.showFrameTime)
    }

    @Test
    fun FpsCounter_EachToggleSurvivesARestart() {
        manager().apply { loadSettings() }.update { it.copy(showFpsCounter = false) }
        manager().apply { loadSettings() }.editorSettings.let {
            assertFalse(it.showFpsCounter)
            assertTrue(it.showFrameTime)
        }
        manager().apply { loadSettings() }.update { it.copy(showFpsCounter = true, showFrameTime = false) }
        manager().apply { loadSettings() }.editorSettings.let {
            assertTrue(it.showFpsCounter)
            assertFalse(it.showFrameTime)
        }
    }

    @Test
    fun FpsCounter_SettingsMenuTogglesFlipAndSave() {
        val settings = manager().apply { loadSettings() }
        val menu = SettingsMenuBuilder(mockk(relaxed = true), settings, events)
        assertTrue(menu.action("show_fps_counter")!!.checked)
        menu.action("show_fps_counter")!!.run()
        menu.action("show_frame_time")!!.run()
        assertFalse(menu.action("show_fps_counter")!!.checked)
        assertFalse(menu.action("show_frame_time")!!.checked)
        manager().apply { loadSettings() }.editorSettings.let { assertFalse(it.showFpsCounter || it.showFrameTime) }
    }
}
