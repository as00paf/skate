package com.pafoid.skate.editor.settings

import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.ui.menus.SettingsMenuBuilder
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class GamepadOverlayDefaultsTest {
    @TempDir
    lateinit var dir: File

    private fun startEditor() = EditorSettingsManager(
        Serializer(), EventSystem(), mockk(relaxed = true), mockk(relaxed = true), File(dir, "editor.config"),
    ).also { it.loadSettings() }

    @Test
    fun GamepadOverlay_NewProfile_IsHiddenAndSmall() {
        val settings = startEditor().editorSettings
        assertFalse(settings.showGamepadOverlay)
        assertEquals(0.12f, settings.gamepadOverlaySize)
    }

    @Test
    fun GamepadOverlay_TurnedOnFromTheMenu_IsKeptAfterARestart() {
        val action = SettingsMenuBuilder(mockk(relaxed = true), startEditor()).action("show_gamepad_overlay")
        val entry = requireNotNull(action) { "no Show Gamepad Overlay entry" }
        assertFalse(entry.checked)

        entry.run()

        assertTrue(startEditor().editorSettings.showGamepadOverlay)
    }
}
