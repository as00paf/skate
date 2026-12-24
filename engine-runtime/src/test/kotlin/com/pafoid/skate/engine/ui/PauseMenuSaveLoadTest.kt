package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.assets.save.GameSaves
import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.assets.save.SaveGameStore
import com.pafoid.skate.engine.assets.save.SaveParticipant
import com.pafoid.skate.engine.assets.save.SaveSections
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** The pause menu's Save and Load, with mouse and gamepad, through [GameSaves]. */
class PauseMenuSaveLoadTest {

    @TempDir
    lateinit var dir: File

    /** The game's own state, saved as a game section. */
    private class Score : SaveParticipant {
        var points = 0
        override fun write(save: SaveGame) = save.put(SaveSections.game("score"), byteArrayOf(points.toByte()))
        override fun read(save: SaveGame) { save[SaveSections.game("score")]?.let { points = it[0].toInt() } }
    }

    private var frame = UiInputFrame()
    private val manager = SystemManager()
    private val actions = PauseMenuActions()
    private val pause = PauseMenuSystem(setFrozen = { manager.paused = it }, actions = actions)
    private val input = UiInputSystem { frame }.also { it.onPause = pause::open }
    private val scene = playingLevel()
    private val score = Score()
    private val saves by lazy { GameSaves(SaveGameStore(dir)).also { it.register(score) } }

    init {
        listOf(pause, UiLayoutSystem(screen = { UiScreenSize(1920, 1080) }), input).forEach { manager.addSystem(it) }
        manager.start()
        manager.loadScene(scene)
        scene.isRunning = true
        step()
    }

    private fun step(f: UiInputFrame = UiInputFrame()) {
        frame = f
        manager.update(1f / 60f)
    }

    private fun esc() = step(UiInputFrame(cancel = true, pause = true))

    private fun click(name: String) {
        val r = PauseMenu.find(pause.menu.orFail(), name).orFail().requireComponent<UIElementComponent>().rect
        val s = pause.menu.orFail().requireComponent<UICanvasComponent>().scale
        val x = (r.x + r.w / 2f) * s
        val y = (r.y + r.h / 2f) * s
        step(UiInputFrame(x, y))
        step(UiInputFrame(x, y, pointerDown = true, pointerPressed = true))
        step(UiInputFrame(x, y, pointerReleased = true))
    }

    private fun label(name: String) =
        PauseMenu.find(pause.menu.orFail(), name).orFail().requireComponent<UIButtonComponent>().labelKey
    private fun element(name: String) =
        PauseMenu.find(pause.menu.orFail(), name).orFail().requireComponent<UIElementComponent>()
    private fun focused() = UiTree.elements(pause.menu.orFail()).firstOrNull { it.go.uId == input.focusedId }?.go?.name

    @Test
    fun saveFromTheMenu_ThenLoadItBack_WithTheMouse() {
        actions.useSaves { saves }
        score.points = 7
        esc()
        click(PauseMenu.SAVE)
        assertTrue(File(dir, "${PauseMenu.SAVE_SLOT}.sksave").isFile, "saved in the quick save slot")
        assertEquals("pause.saved", label(PauseMenu.SAVE))
        assertTrue(pause.isOpen, "saving keeps the menu open")

        esc()
        score.points = 42
        esc()
        assertEquals("pause.save", label(PauseMenu.SAVE), "reopening resets the label")
        click(PauseMenu.LOAD)
        assertEquals(7, score.points)
        assertFalse(pause.isOpen, "loading resumes the game")
        assertFalse(manager.paused)
    }

    @Test
    fun saveAndLoad_WithTheGamepad() {
        actions.useSaves { saves }
        score.points = 3
        esc()
        step()
        assertEquals(PauseMenu.RESUME, focused())
        step(UiInputFrame(navigate = setOf(UiDirection.DOWN)))
        step(UiInputFrame(navigate = setOf(UiDirection.DOWN)))
        val onRow = focused()
        assertTrue(onRow == PauseMenu.SAVE || onRow == PauseMenu.LOAD, "down from Restart reaches the Save row: $onRow")
        if (onRow == PauseMenu.LOAD) step(UiInputFrame(navigate = setOf(UiDirection.LEFT)))
        assertEquals(PauseMenu.SAVE, focused())
        step(UiInputFrame(confirm = true))
        assertEquals("pause.saved", label(PauseMenu.SAVE))

        score.points = 9
        step(UiInputFrame(navigate = setOf(UiDirection.RIGHT)))
        assertEquals(PauseMenu.LOAD, focused())
        step(UiInputFrame(confirm = true))
        assertEquals(3, score.points)
        assertFalse(pause.isOpen)
    }

    @Test
    fun loadWithoutASave_SaysSo_AndStaysOpen() {
        actions.useSaves { saves }
        esc()
        click(PauseMenu.LOAD)
        assertEquals("pause.load_empty", label(PauseMenu.LOAD))
        assertTrue(pause.isOpen)
    }

    @Test
    fun loadOfAnotherEngineVersionsSave_SaysSo() {
        GameSaves(SaveGameStore(dir, engineVersion = "0.0.1")).save(PauseMenu.SAVE_SLOT, scene)
        val newer = GameSaves(SaveGameStore(dir, engineVersion = "9.9.9"))
        actions.useSaves { newer }
        esc()
        click(PauseMenu.LOAD)
        assertEquals("pause.load_version", label(PauseMenu.LOAD))
        assertTrue(pause.isOpen)
    }

    @Test
    fun failingSave_SaysSo() {
        actions.save = { error("disk full") }
        esc()
        assertFalse(pause.save())
        assertEquals("pause.save_failed", label(PauseMenu.SAVE))
    }

    @Test
    fun withoutSaves_SaveAndLoadAreDisabled() {
        esc()
        assertFalse(element(PauseMenu.SAVE).interactable)
        assertFalse(element(PauseMenu.LOAD).interactable)
        assertFalse(pause.save())
        assertFalse(pause.load())
        esc()

        actions.useSaves { saves }
        esc()
        assertTrue(element(PauseMenu.SAVE).interactable)
        assertTrue(element(PauseMenu.LOAD).interactable)
        esc()

        actions.useSaves { null }
        esc()
        assertFalse(element(PauseMenu.SAVE).interactable)
        assertFalse(pause.save(), "a project closed: nothing to save to")
    }

    @Test
    fun saveAndLoad_UseThePlayingScene() {
        var saved: Scene? = null
        var loaded: Scene? = null
        actions.save = { saved = it }
        actions.load = { loaded = it; true }
        esc()
        click(PauseMenu.SAVE)
        esc()
        esc()
        click(PauseMenu.LOAD)
        assertSame(scene, saved)
        assertSame(scene, loaded)
    }

    @Test
    fun theRowFitsThePanel_AndEveryLabelHasAString() {
        val row = element(PauseMenu.SAVE_ROW)
        esc()
        val save = element(PauseMenu.SAVE).rect
        val load = element(PauseMenu.LOAD).rect
        assertEquals(row.rect.w, load.x + load.w - save.x, 0.5f, "Save and Load fill the row")
        val strings = listOf("hud.properties", "hud_fr.properties").map { name ->
            java.util.Properties().apply { File("assets/Data/strings/game/$name").reader(Charsets.UTF_8).use(::load) }
        }
        for (key in listOf("pause.save", "pause.load", "pause.saved", "pause.save_failed", "pause.load_empty", "pause.load_version", "pause.load_failed")) {
            strings.forEach { assertNotNull(it.getProperty(key), key) }
        }
    }
}
