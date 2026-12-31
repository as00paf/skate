package com.pafoid.skate.cli

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptSceneSwitcher
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.templates.FallingBlocksTemplate
import com.pafoid.skate.templates.Instructions
import java.io.File
import java.nio.file.Files
import kotlin.math.roundToInt
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val LEFT = 263
private const val RIGHT = 262
private const val UP = 265
private const val SPACE = 32
private const val R = 82
private const val H = 72
private const val COLS = FallingBlocksTemplate.COLS
private const val ROWS = FallingBlocksTemplate.ROWS

class FallingBlocksTemplateTest {

    private class FakeSwitcher : ScriptSceneSwitcher {
        val requested = mutableListOf<String>()
        override val currentName = "Game"
        override fun request(name: String) = requested.add(name)
    }

    private val input = TemplateInput(FallingBlocksTemplate.instructions.withToggle(FallingBlocksTemplate.inputActions))
    private val held = mutableSetOf<Int>()
    private val switcher = FakeSwitcher()
    private val logs = mutableListOf<String>()
    private val errors = mutableListOf<ScriptError>()
    private lateinit var dir: File
    private lateinit var project: File
    private lateinit var scene: Scene
    private lateinit var runtime: ScriptRuntime
    private lateinit var component: ScriptComponent
    private lateinit var scripts: List<ScriptComponent>

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("skate-falling-blocks").toFile()
        project = TestProjects.sample("falling-blocks", dir)
        scene = TestProjects.scenes(project).first { it.name == "Game" }
        component = scene.children.first { it.name == "BlocksController" }.requireComponent<ScriptComponent>()
        component.properties["seed"] = "7"
        scripts = scene.children.mapNotNull { it.getComponent<ScriptComponent>() }
        val registry = ScriptHostRegistry().apply { register(KotlinScriptHost()) }
        runtime = ScriptRuntime(
            registry, ScriptServices(input = input.script, scenes = switcher), sceneRoot = { scene },
            onError = { errors += it }, logSink = { _, m -> logs += m },
        )
    }

    @AfterTest
    fun tearDown() {
        runtime.stop()
        dir.deleteRecursively()
    }

    private fun frame(vararg keys: Int, button: Int? = null) {
        input.keys.clear()
        input.keys.addAll(held)
        input.keys.addAll(keys.toList())
        input.buttons.clear()
        button?.let { input.buttons += it }
        input.update()
        runtime.update(scripts, 1f / 60f)
    }

    private fun named(prefix: String) = scene.children.filter { it.name.startsWith(prefix) }
        .sortedBy { it.name.substringAfter('_').toInt() }

    private fun shown(go: GameObject) = go.requireComponent<Transform>().translation.y > -500f

    private fun cellOf(go: GameObject): Pair<Int, Int> {
        val p = go.requireComponent<Transform>().translation
        return (p.x + (COLS - 1) / 2f).roundToInt() to (ROWS - 1 - p.y).roundToInt()
    }

    private fun shownCells() = named("Cell_").filter(::shown)
    private fun piece() = shownCells().takeLast(4).map(::cellOf)
    private fun lockedBoard(): Array<BooleanArray> {
        val board = Array(ROWS) { BooleanArray(COLS) }
        shownCells().dropLast(4).map(::cellOf).forEach { (c, r) -> board[r][c] = true }
        return board
    }

    private fun findDeep(go: GameObject, name: String): GameObject? =
        go.children.firstNotNullOfOrNull { if (it.name == name) it else findDeep(it, name) }

    private fun text(name: String): UITextComponent =
        scene.children.firstNotNullOf { findDeep(it, name) ?: it.takeIf { go -> go.name == name } }.requireComponent()

    private fun visible(name: String) =
        checkNotNull(text(name).gameObject).requireComponent<UIElementComponent>().visible
    private fun number(name: String) = text(name).args.first().toInt()

    private fun fits(board: Array<BooleanArray>, cells: List<Pair<Int, Int>>) =
        cells.all { (c, r) -> c in 0 until COLS && r < ROWS && (r < 0 || !board[r][c]) }

    private fun score(board: Array<BooleanArray>, cells: List<Pair<Int, Int>>): Double {
        val b = Array(ROWS) { board[it].copyOf() }
        cells.forEach { (c, r) -> if (r >= 0) b[r][c] = true }
        val full = b.count { row -> row.all { it } }
        val rows = b.filter { row -> !row.all { it } }
        val kept = List(full) { BooleanArray(COLS) } + rows
        val heights = (0 until COLS).map { c -> kept.indexOfFirst { it[c] }.let { if (it < 0) 0 else ROWS - it } }
        val holes = (0 until COLS).sumOf { c ->
            val top = kept.indexOfFirst { it[c] }
            if (top < 0) 0 else (top until ROWS).count { !kept[it][c] }
        }
        val bumps = heights.zipWithNext { a, b2 -> kotlin.math.abs(a - b2) }.sum()
        return 0.76 * full - 0.51 * heights.sum() - 0.36 * holes - 0.18 * bumps
    }

    private fun playOnePiece() {
        val board = lockedBoard()
        val orientations = (0 until 4).map { piece().also { frame(UP); frame() } }
        var best = 0 to 0
        var bestScore = Double.NEGATIVE_INFINITY
        orientations.forEachIndexed { turns, cells ->
            val minCol = cells.minOf { it.first }
            val width = cells.maxOf { it.first } - minCol + 1
            for (left in 0..COLS - width) {
                var shifted = cells.map { (c, r) -> c - minCol + left to r }
                if (!fits(board, shifted)) continue
                while (fits(board, shifted.map { (c, r) -> c to r + 1 })) shifted = shifted.map { (c, r) -> c to r + 1 }
                val s = score(board, shifted)
                if (s > bestScore) { bestScore = s; best = turns to left }
            }
        }
        repeat(best.first) { frame(UP); frame() }
        repeat(COLS) {
            val minCol = piece().minOf { it.first }
            when {
                minCol > best.second -> { frame(LEFT); frame() }
                minCol < best.second -> { frame(RIGHT); frame() }
                else -> return@repeat
            }
        }
        frame(SPACE)
        frame()
    }

    @Test
    fun FallingBlocks_AFullGameIsPlayableWithTheKeyboard() {
        frame()
        assertEquals(4, piece().size)
        var pieces = 0
        var popup = false
        var flashed = false
        while (number("LinesText") < 20 && pieces < 300) {
            playOnePiece()
            pieces++
            popup = popup || visible("ClearText")
            flashed = flashed || named("Flash_").any(::shown)
            assertTrue(errors.isEmpty(), errors.toString())
        }
        assertTrue(popup, "no line-clear popup")
        assertTrue(flashed, "no flash over the cleared rows")
        val levelUpObject = scene.children.first { it.name == "SfxLevel" }
        val levelUp = requireNotNull(levelUpObject.getComponent<AudioComponent>()) { "SfxLevel has no audio" }
        assertTrue(levelUp.playRequested, "no level-up sound")
        assertTrue(number("LinesText") >= 20, "only ${number("LinesText")} lines in $pieces pieces")
        assertTrue(number("ScoreText") > 20 * 100, "score ${number("ScoreText")}")
        assertTrue(number("LevelText") >= 3, "level ${number("LevelText")}")
        assertTrue(scene.children.first { it.name == "SfxClear" }.requireComponent<AudioComponent>().playRequested)

        var drops = 0
        while (!logs.any { "gameover" in it } && drops < 100) { frame(SPACE); frame(); drops++ }
        assertTrue(logs.any { "gameover" in it }, logs.takeLast(5).toString())
        listOf("GameOverText", "FinalScoreText", "RestartText").forEach {
            assertTrue(visible(it), "$it hidden at game over")
        }
        assertEquals(text("ScoreText").args.first(), text("FinalScoreText").args.first())
        assertEquals(number("ScoreText"), number("BestText"))
        assertTrue(scene.children.first { it.name == "SfxOver" }.requireComponent<AudioComponent>().playRequested)
        val shade = scene.children.first { it.name == "Shade" }.requireComponent<Transform>()
        assertTrue(shade.translation.y > 0f, "board not dimmed")

        repeat(120) { frame() }
        assertTrue(switcher.requested.isEmpty(), switcher.requested.toString())
        repeat(80) { frame() }
        assertEquals(listOf("GameOver"), switcher.requested)

        val best = number("BestText")
        frame(R)
        assertEquals(4, shownCells().size)
        assertEquals(0, number("ScoreText"))
        FallingBlocksTemplate.OVERLAY_TEXTS.forEach { assertFalse(visible(it), "$it still shown after restart") }
        assertEquals(best, number("BestText"))
        assertTrue(errors.isEmpty(), errors.toString())
    }

    @Test
    fun FallingBlocks_TheInstructionsKeyWorksDuringAGame() {
        frame()
        assertTrue(visible(Instructions.PANEL))
        frame(H)
        assertFalse(visible(Instructions.PANEL))
        frame()
        frame(H)
        assertTrue(visible(Instructions.PANEL))
        assertEquals(emptyList(), errors)
    }
}
