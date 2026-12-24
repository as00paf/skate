package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** The project chooses which registered game options the pause menu shows. */
class HiddenGameOptionsTest {

    private val dir: File = kotlin.io.path.createTempDirectory("hidden-options").toFile()
    private val store = GameSettingsStore(gameSettingsFileIn(dir), LoggerService())
    private val applied = mutableListOf<String>()
    private val mode = GameOption("demo.mode", listOf("a", "b"), "a", { "mode.$it" }, { applied += "mode=$it" })
    private val hints = GameOption("demo.hints", listOf("on", "off"), "on", { "hints.$it" }, { applied += "hints=$it" })
    private val options = GameOptions().also { it.register(mode); it.register(hints) }

    @AfterEach
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun menu() = PauseMenuSystem(setFrozen = {}, options = options, settings = { store }).also { it.init(playingLevel()) }

    private fun row(system: PauseMenuSystem, option: GameOption) = PauseMenu.find(system.menu.orFail(), PauseMenu.OPTION_PREFIX + option.id)

    private fun panelHeight(system: PauseMenuSystem) =
        PauseMenu.find(system.menu.orFail(), PauseMenu.PANEL).orFail().requireComponent<UIElementComponent>().height

    @Test
    fun shown_KeepsRegistrationOrder_WithoutTheHiddenIds() {
        assertEquals(listOf(mode, hints), options.shown(emptySet()))
        assertEquals(listOf(hints), options.shown(setOf(mode.id, "unknown")))
    }

    @Test
    fun withOptionShown_HidesAndShowsAgain() {
        val hidden = GameSettings().withOptionShown(mode.id, false)
        assertEquals(setOf(mode.id), hidden.hiddenOptions)
        assertEquals(emptySet<String>(), hidden.withOptionShown(mode.id, true).hiddenOptions)
    }

    @Test
    fun hiddenOption_HasNoRow_ButStillAppliesItsSavedValue() {
        store.update { it.copy(options = mapOf(mode.id to "b")).withOptionShown(mode.id, false) }

        val system = menu()

        assertNull(row(system, mode))
        assertNotNull(row(system, hints))
        assertEquals(PauseMenu.PANEL_HEIGHT + PauseMenu.OPTION_ROW_HEIGHT, panelHeight(system))
        assertEquals(listOf("mode=b", "hints=on"), applied)
    }

    @Test
    fun hidingWhileRunning_RebuildsTheRowsOnTheNextFrame() {
        val system = menu()
        assertNotNull(row(system, hints))

        store.update { it.withOptionShown(hints.id, false) }
        system.update(1f / 60f)
        assertNull(row(system, hints))
        assertEquals(PauseMenu.PANEL_HEIGHT + PauseMenu.OPTION_ROW_HEIGHT, panelHeight(system))

        store.update { it.withOptionShown(hints.id, true) }
        system.update(1f / 60f)
        assertNotNull(row(system, hints))
        assertEquals(PauseMenu.PANEL_HEIGHT + 2 * PauseMenu.OPTION_ROW_HEIGHT, panelHeight(system))
    }

    @Test
    fun shown_WithAScene_LeavesOutOptionsNotShownInIt() {
        val marked = GameOption("demo.marked", listOf("a"), "a", { it }, {})
            .also { o -> o.shownIn = { scene -> scene.children.any { it.name == "Marker" } } }
        options.register(marked)
        val scene = Scene("Level")

        assertEquals(listOf(mode, hints), options.shown(emptySet(), scene))
        assertEquals(listOf(mode, hints, marked), options.shown(emptySet()), "no scene: every option")
        scene.addChild(GameObject("Marker"))
        assertEquals(listOf(mode, hints, marked), options.shown(emptySet(), scene))
    }

    @Test
    fun optionNotShownInTheScene_HasNoRow_IsStillApplied_AndAppearsWhenTheMenuOpensOverIt() {
        val marked = GameOption("demo.marked", listOf("x", "y"), "x", { "marked.$it" }, { applied += "marked=$it" })
            .also { o -> o.shownIn = { scene -> scene.children.any { it.name == "Marker" } } }
        options.register(marked)
        store.update { it.copy(options = mapOf(marked.id to "y")) }

        val system = menu()
        system.update(1f / 60f)
        assertNull(row(system, marked))
        assertEquals(PauseMenu.PANEL_HEIGHT + 2 * PauseMenu.OPTION_ROW_HEIGHT, panelHeight(system))
        assertTrue("marked=y" in applied, "a hidden option still takes its saved value")

        system.scene.addChild(GameObject("Marker"))
        system.scene.isRunning = true
        system.open()
        assertNotNull(row(system, marked))
        assertEquals(PauseMenu.PANEL_HEIGHT + 3 * PauseMenu.OPTION_ROW_HEIGHT, panelHeight(system))
    }

    @Test
    fun hiddenOptions_AreSaved_AndReadBack() {
        store.update { it.withOptionShown(hints.id, false) }
        assertEquals(setOf(hints.id), GameSettingsStore(store.file, LoggerService()).settings.hiddenOptions)
    }

    @Test
    fun export_TakesTheProjectsHiddenOptions_OverThePlayersFile() {
        val editor = GameSettings(hiddenOptions = setOf(mode.id))
        val player = GameSettings(hiddenOptions = setOf(hints.id))

        assertEquals(setOf(mode.id), player.withEditorChoices(editor, listOf("en"), "en").hiddenOptions)
        assertEquals(emptySet<String>(), player.withEditorChoices(GameSettings(), listOf("en"), "en").hiddenOptions)
    }
}
