package com.pafoid.skate.cli

import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.save.GameSaves
import com.pafoid.skate.engine.assets.save.SAVE_EXTENSION
import com.pafoid.skate.engine.assets.save.SaveGameStore
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptSaveData
import com.pafoid.skate.engine.scripting.runtime.ScriptSceneSwitcher
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.templates.Instructions
import com.pafoid.skate.templates.TetrisTemplate
import java.io.File
import java.nio.file.Files
import kotlin.math.roundToInt
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val SPACE = 32

class TetrisMenuTest {

    private class Switcher(override val currentName: String) : ScriptSceneSwitcher {
        val requested = mutableListOf<String>()
        override fun request(name: String) = requested.add(name)
    }

    private inner class Running(val scene: Scene, data: ScriptSaveData, saves: GameSaves) {
        val switcher = Switcher(scene.name)
        val runtime = ScriptRuntime(
            registry, ScriptServices(input = input.script, scenes = switcher, saves = { saves }, saveData = data),
            sceneRoot = { scene }, onError = { errors += it }, logSink = { _, m -> logs += m },
        )
        private val scripts = all(scene).mapNotNull { it.getComponent<ScriptComponent>() }

        fun frame(vararg keys: Int) {
            input.keys.clear()
            input.keys.addAll(keys.toList())
            input.update()
            runtime.update(scripts, 1f / 60f)
            assertTrue(errors.isEmpty(), errors.toString())
        }

        fun click(name: String) {
            runtime.postUiClick(find(scene, name))
            frame()
        }
    }

    private val registry = ScriptHostRegistry().apply { register(KotlinScriptHost()) }
    private val input = TemplateInput(TetrisTemplate.inputActions)
    private val errors = mutableListOf<ScriptError>()
    private val logs = mutableListOf<String>()
    private val running = mutableListOf<Running>()
    private lateinit var dir: File
    private lateinit var project: File
    private lateinit var saveDir: File

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("skate-tetris-menu").toFile()
        project = TestProjects.sample(TetrisTemplate.ID, dir)
        saveDir = File(dir, "saves")
    }

    @AfterTest
    fun tearDown() {
        running.forEach { it.runtime.stop() }
        dir.deleteRecursively()
    }

    private fun play(sceneName: String, data: ScriptSaveData = ScriptSaveData()): Running {
        val saves = GameSaves(SaveGameStore(saveDir)).apply { register(data) }
        val scene = TestProjects.scenes(project).first { it.name == sceneName }
        all(scene).mapNotNull { it.getComponent<ScriptComponent>() }.forEach { it.properties["seed"] = "7" }
        return Running(scene, data, saves).also { running += it }
    }

    private fun all(go: GameObject): List<GameObject> = listOf(go) + go.children.flatMap(::all)

    private inline fun <reified T : Component> GameObject.required(): T =
        requireNotNull(getComponent<T>()) { "$name has no ${T::class.simpleName}" }

    private fun find(scene: Scene, name: String) = all(scene).first { it.name == name }

    private fun text(scene: Scene, name: String) = find(scene, name).required<UITextComponent>()

    private fun visible(scene: Scene, name: String) = find(scene, name).required<UIElementComponent>().visible

    private fun heights(scene: Scene, prefix: String) =
        all(scene).filter { it.name.startsWith(prefix) }.map { it.required<Transform>().translation.y }

    private fun padShown(scene: Scene) = find(scene, "TouchPad").required<UICanvasComponent>().visible

    private fun pieceColumns(scene: Scene): List<Int> = all(scene).filter { it.name.startsWith("Cell_") }
        .sortedBy { it.name.substringAfter('_').toInt() }
        .map { it.required<Transform>().translation }
        .filter { it.y > -500f }
        .takeLast(4)
        .map { (it.x + (TetrisTemplate.COLS - 1) / 2f).roundToInt() }

    private fun dropUntilGameOver(game: Running) {
        game.frame()
        var drops = 0
        while (!logs.any { "gameover" in it } && drops < 200) {
            game.frame(SPACE)
            game.frame()
            drops++
        }
        assertTrue(logs.any { "gameover" in it }, logs.takeLast(5).toString())
    }

    @Test
    fun TheMenuIsTheFirstScene_AndPlayOpensTheGame() {
        assertEquals(TetrisTemplate.MENU_SCENE, TetrisTemplate.sceneNames.first())
        val saved = Regex(""""defaultScene"\s*:\s*"([^"]*)"""").find(project.readText())?.groupValues?.get(1)
        val default = saved?.let { AssetPaths.resolveProjectReference(it, project.parentFile) }
        assertEquals("${TetrisTemplate.MENU_SCENE}.scene", default?.substringAfterLast('/'), "the default scene")
        val menu = play(TetrisTemplate.MENU_SCENE)
        menu.frame()
        assertEquals(listOf("0"), text(menu.scene, "BestText").args)
        val play = find(menu.scene, "PlayButton").required<UIElementComponent>()
        assertTrue(play.initialFocus, "Enter or the gamepad's A alone starts")
        val decoY = heights(menu.scene, "Deco_")
        assertEquals(28, decoY.size)
        assertTrue(decoY.all { it > -500f }, "the menu's pieces are not shown")
        menu.frame()
        assertTrue(heights(menu.scene, "Deco_") != decoY, "the menu's pieces do not move")

        menu.click("PlayButton")
        menu.click("PlayButton")
        assertEquals(listOf(TetrisTemplate.SCENE_NAME), menu.switcher.requested)
    }

    @Test
    fun ANewBestScore_IsSaved_AndTheNextRunShowsIt_OnTheMenuTheGameAndTheGameOverScreen() {
        val game = play(TetrisTemplate.SCENE_NAME)
        dropUntilGameOver(game)
        val score = text(game.scene, "ScoreText").args.first().toInt()
        assertTrue(score > 0)
        assertTrue(File(saveDir, "${TetrisTemplate.SAVE_SLOT}.$SAVE_EXTENSION").isFile, "nothing saved")

        val over = play(TetrisTemplate.GAME_OVER_SCENE)
        over.frame()
        assertEquals(listOf("$score"), text(over.scene, "BestText").args, "the game-over screen reads the saved best")

        val menu = play(TetrisTemplate.MENU_SCENE)
        menu.frame()
        assertEquals(listOf("$score"), text(menu.scene, "BestText").args)

        logs.clear()
        val again = play(TetrisTemplate.SCENE_NAME)
        again.frame()
        assertEquals(listOf("$score"), text(again.scene, "BestText").args)
        dropUntilGameOver(again)
        assertEquals(listOf("$score"), text(play(TetrisTemplate.MENU_SCENE).also { it.frame() }.scene, "BestText").args)
    }

    @Test
    fun TheGameOverScreen_ShowsTheResult_AndItsButtonsLeave() {
        val run = ScriptSaveData()
        val game = play(TetrisTemplate.SCENE_NAME, run)
        dropUntilGameOver(game)
        val score = text(game.scene, "ScoreText").args.first()
        val lines = text(game.scene, "LinesText").args.first()
        val over = play(TetrisTemplate.GAME_OVER_SCENE, run)
        over.frame()
        assertEquals(listOf(score), text(over.scene, "FinalScoreText").args)
        assertEquals(lines, text(over.scene, "StatsText").args.first())
        assertTrue(visible(over.scene, "NewBestText"), "a first score is a new best")
        over.click("MenuButton")
        over.click("AgainButton")
        assertEquals(listOf(TetrisTemplate.MENU_SCENE), over.switcher.requested, "only the first button counts")

        val restart = play(TetrisTemplate.GAME_OVER_SCENE)
        restart.frame()
        assertFalse(visible(restart.scene, "NewBestText"), "nothing handed over: no new best")
        restart.click("AgainButton")
        assertEquals(listOf(TetrisTemplate.SCENE_NAME), restart.switcher.requested)
    }

    @Test
    fun TheTouchControls_AreOffByDefault_TurnOnFromTheMenu_AndPlayTheGame() {
        val first = play(TetrisTemplate.SCENE_NAME)
        first.frame()
        assertFalse(padShown(first.scene), "the touch pad shows by default")

        val menu = play(TetrisTemplate.MENU_SCENE)
        menu.frame()
        val label = find(menu.scene, "TouchButton").required<UIButtonComponent>()
        assertEquals(listOf("@tetris.off"), label.labelArgs)
        menu.click("TouchButton")
        assertEquals(listOf("@tetris.on"), label.labelArgs)

        val game = play(TetrisTemplate.SCENE_NAME)
        game.frame()
        assertTrue(padShown(game.scene), "the choice was not kept")
        TetrisTemplate.TOUCH_BUTTONS.forEach { find(game.scene, it) }
        val start = pieceColumns(game.scene)
        game.click("TouchLeft")
        assertEquals(start.map { it - 1 }, pieceColumns(game.scene), "Left moves the piece one column")
        game.click("TouchRight")
        game.click("TouchRight")
        assertEquals(start.map { it + 1 }, pieceColumns(game.scene))
        game.click("TouchPause")
        assertTrue(visible(game.scene, "PausedText"))
        game.click("TouchLeft")
        assertEquals(start.map { it + 1 }, pieceColumns(game.scene), "a tap moved the piece while paused")
        game.click("TouchPause")
        val cells = heights(game.scene, "Cell_").count { it > -500f }
        game.click("TouchDrop")
        assertEquals(cells + 4, heights(game.scene, "Cell_").count { it > -500f }, "Drop locks the piece")

        val off = play(TetrisTemplate.MENU_SCENE)
        off.frame()
        off.click("TouchButton")
        val last = play(TetrisTemplate.SCENE_NAME)
        last.frame()
        assertFalse(padShown(last.scene))
    }

    private fun canvasShown(scene: Scene, name: String) = find(scene, name).required<UICanvasComponent>().visible

    @Test
    fun TheHints_NameKeysByDefault_AndTheTouchButtonsWithTouchControlsOn() {
        val plain = play(TetrisTemplate.MENU_SCENE)
        plain.frame()
        assertTrue(canvasShown(plain.scene, Instructions.CANVAS))
        assertFalse(canvasShown(plain.scene, TetrisTemplate.TOUCH_HELP))
        val keyboard = play(TetrisTemplate.SCENE_NAME)
        dropUntilGameOver(keyboard)
        assertTrue(visible(keyboard.scene, "RestartText"))
        assertEquals("tetris.paused", text(keyboard.scene, "PausedText").key)
        val keyboardOver = play(TetrisTemplate.GAME_OVER_SCENE)
        keyboardOver.frame()
        assertEquals("tetris.gameover.hint", text(keyboardOver.scene, "Hint").key)

        plain.click("TouchButton")
        assertFalse(canvasShown(plain.scene, Instructions.CANVAS), "the keyboard help stays with touch controls on")
        assertTrue(canvasShown(plain.scene, TetrisTemplate.TOUCH_HELP))
        val again = play(TetrisTemplate.MENU_SCENE)
        again.frame()
        assertTrue(canvasShown(again.scene, TetrisTemplate.TOUCH_HELP), "a new run shows the keyboard help")

        logs.clear()
        val game = play(TetrisTemplate.SCENE_NAME)
        game.frame()
        game.click("TouchPause")
        assertTrue(visible(game.scene, "PausedText"))
        assertEquals("tetris.paused.touch", text(game.scene, "PausedText").key)
        game.click("TouchPause")
        dropUntilGameOver(game)
        assertTrue(visible(game.scene, "GameOverText"))
        assertFalse(visible(game.scene, "RestartText"), "the restart key shows with touch controls on")
        val over = play(TetrisTemplate.GAME_OVER_SCENE)
        over.frame()
        assertEquals("tetris.gameover.hint.touch", text(over.scene, "Hint").key)

        again.click("TouchButton")
        assertTrue(canvasShown(again.scene, Instructions.CANVAS))
        assertFalse(canvasShown(again.scene, TetrisTemplate.TOUCH_HELP))
    }
}
