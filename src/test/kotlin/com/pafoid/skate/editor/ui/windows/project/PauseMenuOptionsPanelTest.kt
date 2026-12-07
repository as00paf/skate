package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** GUI-24: Project Settings › Game › Pause menu options saves each tick in the project's game.settings.json. */
class PauseMenuOptionsPanelTest {

    @TempDir
    lateinit var dir: File

    @Test
    fun setShown_SavesTheChoiceToDisk() {
        val store = GameSettingsStore(gameSettingsFileIn(dir), LoggerService())

        PauseMenuOptionsPanel.setShown(store, "engine.frameRate", false)
        assertEquals(setOf("engine.frameRate"), GameSettingsStore(store.file, LoggerService()).settings.hiddenOptions)

        PauseMenuOptionsPanel.setShown(store, "engine.frameRate", true)
        assertEquals(emptySet<String>(), GameSettingsStore(store.file, LoggerService()).settings.hiddenOptions)
    }
}
