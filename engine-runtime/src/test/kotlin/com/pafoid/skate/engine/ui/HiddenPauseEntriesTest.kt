package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import java.io.File

/** A project hides built-in pause menu rows through `game.settings.json`. */
class HiddenPauseEntriesTest {

    private val dir: File = kotlin.io.path.createTempDirectory("hidden-entries").toFile()
    private val store = GameSettingsStore(gameSettingsFileIn(dir), LoggerService())
    private val mode = GameOption("demo.mode", listOf("a", "b"), "a", { "mode.$it" }, {})
    private val options = GameOptions().also { it.register(mode) }
    private val scene = playingLevel()

    @AfterEach
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun menu() = PauseMenuSystem(setFrozen = {}, options = options, settings = { store }).also { it.init(scene) }

    private fun rows(system: PauseMenuSystem) = PauseMenu.definition(system.menu.orFail()).map { it.name }

    private fun panelHeight(system: PauseMenuSystem) =
        PauseMenu.find(system.menu.orFail(), PauseMenu.PANEL).orFail().requireComponent<UIElementComponent>().height

    private val option = PauseMenu.OPTION_PREFIX + mode.id

    @Test
    fun HiddenEntries_NoneHidden_KeepsTheFullMenu() {
        val system = menu()
        assertEquals(
            listOf("Title", "Resume", "Restart", "SaveLoad", "Language", option, "Quit", "VolumeLabel", "Volume"),
            rows(system),
        )
        assertEquals(PauseMenu.PANEL_HEIGHT + PauseMenu.OPTION_ROW_HEIGHT, panelHeight(system))
    }

    @Test
    fun HiddenEntries_HiddenRowsLeaveTheMenuAndThePanelShrinks() {
        store.update { it.copy(hiddenEntries = setOf(PauseMenu.SAVE_ROW, PauseMenu.VOLUME)) }
        val system = menu()
        assertEquals(listOf("Title", "Resume", "Restart", "Language", option, "Quit"), rows(system))
        val removed = (80f + 16f) + (48f + 16f) + (40f + 16f)
        assertEquals(PauseMenu.PANEL_HEIGHT + PauseMenu.OPTION_ROW_HEIGHT - removed, panelHeight(system))
    }

    @Test
    fun HiddenEntries_OptionsStayWhereLanguageWas() {
        store.update { it.copy(hiddenEntries = setOf(PauseMenu.LANGUAGE)) }
        assertEquals(
            listOf("Title", "Resume", "Restart", "SaveLoad", option, "Quit", "VolumeLabel", "Volume"),
            rows(menu()),
        )
    }

    @Test
    fun HiddenEntries_OpeningWithSaveHidden_DoesNotFail() {
        store.update { it.copy(hiddenEntries = setOf(PauseMenu.SAVE_ROW)) }
        val system = menu()
        scene.isRunning = true
        system.open()
        assertEquals(true, system.isOpen)
        assertFalse(rows(system).contains(PauseMenu.SAVE_ROW))
    }

    @Test
    fun HiddenEntries_ShowingARowAgainRestoresItInPlace() {
        store.update { it.copy(hiddenEntries = setOf(PauseMenu.RESTART)) }
        val system = menu()
        store.update { it.copy(hiddenEntries = emptySet()) }
        system.update(0f)
        assertEquals(
            listOf("Title", "Resume", "Restart", "SaveLoad", "Language", option, "Quit", "VolumeLabel", "Volume"),
            rows(system),
        )
        assertEquals(PauseMenu.PANEL_HEIGHT + PauseMenu.OPTION_ROW_HEIGHT, panelHeight(system))
    }

    @Test
    fun HiddenEntries_TheExportTakesThemFromTheProject() {
        val editor = GameSettings(hiddenEntries = setOf(PauseMenu.SAVE_ROW))
        val player = GameSettings(hiddenEntries = setOf(PauseMenu.RESTART))
        assertEquals(setOf(PauseMenu.SAVE_ROW), player.withEditorChoices(editor, listOf("en"), "en").hiddenEntries)
    }
}
