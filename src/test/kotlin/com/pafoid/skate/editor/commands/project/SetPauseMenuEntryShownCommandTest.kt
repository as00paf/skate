package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.ui.windows.project.PauseMenuOptionsPanel
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ui.GameOptions
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.engine.ui.UiFactory
import com.pafoid.skate.engine.ui.UiKind
import com.pafoid.skate.engine.ui.definition
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class SetPauseMenuEntryShownCommandTest {

    @TempDir
    lateinit var dir: File

    private val store by lazy { GameSettingsStore(gameSettingsFileIn(dir), LoggerService()) }

    private fun reloaded() = GameSettingsStore(store.file, LoggerService()).settings.hiddenEntries

    @Test
    fun hide_SavesTheEntry_AndUndoRestoresIt() {
        val command = SetPauseMenuEntryShownCommand(store, PauseMenu.RESTART, shown = false)
        assertFalse(command.isNoOp)

        command.execute()
        assertEquals(setOf(PauseMenu.RESTART), reloaded())

        command.undo()
        assertEquals(emptySet<String>(), reloaded())
    }

    @Test
    fun show_RemovesOnlyThatEntry_AndUndoHidesItAgain() {
        store.update { it.copy(hiddenEntries = setOf(PauseMenu.VOLUME, PauseMenu.LANGUAGE)) }
        val command = SetPauseMenuEntryShownCommand(store, PauseMenu.VOLUME, shown = true)

        command.execute()
        assertEquals(setOf(PauseMenu.LANGUAGE), reloaded())

        command.undo()
        assertEquals(setOf(PauseMenu.VOLUME, PauseMenu.LANGUAGE), reloaded())
    }

    @Test
    fun isNoOp_WhenAlreadyInThatState_OrNotHideable() {
        assertTrue(SetPauseMenuEntryShownCommand(store, PauseMenu.RESTART, shown = true).isNoOp)
        store.update { it.copy(hiddenEntries = setOf(PauseMenu.RESTART)) }
        assertTrue(SetPauseMenuEntryShownCommand(store, PauseMenu.RESTART, shown = false).isNoOp)
        assertTrue(SetPauseMenuEntryShownCommand(store, PauseMenu.RESUME, shown = false).isNoOp)
        assertTrue(SetPauseMenuEntryShownCommand(store, PauseMenu.QUIT, shown = false).isNoOp)
    }

    @Test
    fun hide_TakesTheRowOutOfTheRunningMenu_AndUndoPutsItBack() {
        val level = Scene("Level").apply {
            isRunning = true
            addChild(UiFactory.create(UiKind.PAUSE_MENU))
        }
        val menu = PauseMenuSystem(setFrozen = {}, options = GameOptions(), settings = { store })
        menu.init(level)
        fun rows() = PauseMenu.definition(menu.menu!!).map { it.name }
        assertTrue(PauseMenu.SAVE_ROW in rows())

        val command = SetPauseMenuEntryShownCommand(store, PauseMenu.SAVE_ROW, shown = false)
        command.execute()
        menu.update(0f)
        assertFalse(PauseMenu.SAVE_ROW in rows())

        command.undo()
        menu.update(0f)
        assertTrue(PauseMenu.SAVE_ROW in rows())
    }

    @Test
    fun panel_ListsEveryHideableEntry() {
        assertEquals(PauseMenu.HIDEABLE_ENTRIES.toSet(), PauseMenuOptionsPanel.ENTRY_LABEL_KEYS.map { it.first }.toSet())
    }

    @Test
    fun panel_ListsEntriesInPauseMenuOrder() {
        assertEquals(PauseMenu.HIDEABLE_ENTRIES, PauseMenuOptionsPanel.ENTRY_LABEL_KEYS.map { it.first })
    }
}
