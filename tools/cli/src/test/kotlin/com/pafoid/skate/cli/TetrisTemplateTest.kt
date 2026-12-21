package com.pafoid.skate.cli

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptSceneSwitcher
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.templates.TetrisTemplate
import java.io.File
import java.nio.file.Files
import kotlin.math.roundToInt
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private const val LEFT = 263
private const val RIGHT = 262
private const val DOWN = 264
private const val UP = 265
private const val SPACE = 32
private const val R = 82
private const val P = 80
private const val Z = 90
private const val COLS = TetrisTemplate.COLS
private const val ROWS = TetrisTemplate.ROWS

class TetrisTemplateTest {

    private class FakeSwitcher : ScriptSceneSwitcher {
        val requested = mutableListOf<String>()
        override val currentName = "Game"
        override fun request(name: String) = requested.add(name)
    }

    private val input = TemplateInput(TetrisTemplate.inputActions)
    private val held = mutableSetOf<Int>()
    private val switcher = FakeSwitcher()
    private val logs = mutableListOf<String>()
    private val errors = mutableListOf<ScriptError>()
    private lateinit var dir: File
    private lateinit var project: File
    private lateinit var scene: Scene
    private lateinit var runtime: ScriptRuntime
    private lateinit var component: ScriptComponent

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("skate-tetris").toFile()
        project = TestProjects.sample("tetris", dir)
        scene = TestProjects.scenes(project).first { it.name == "Game" }
        component = scene.children.first { it.name == "TetrisController" }.getComponent<ScriptComponent>()!!
        component.properties["seed"] = "7"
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

    // One call is one frame at 60 fps

    /** [keys] held for this frame only (press again after a frame without them); [button] is a gamepad button. */
    private fun frame(vararg keys: Int, button: Int? = null) {
        input.keys.clear()
        input.keys.addAll(held)
        input.keys.addAll(keys.toList())
        input.buttons.clear()
        button?.let { input.buttons += it }
        input.update()
        runtime.update(listOf(component), 1f / 60f)
    }

    private fun hold(key: Int, frames: Int) {
        held += key
        repeat(frames) { frame() }
        held -= key
    }


    private fun named(prefix: String) = scene.children.filter { it.name.startsWith(prefix) }
        .sortedBy { it.name.substringAfter('_').toInt() }

    private fun shown(go: GameObject) = go.getComponent<Transform>()!!.translation.y > -500f

    /** A cube's board cell: column from the left, row from the top. */
    private fun cellOf(go: GameObject): Pair<Int, Int> {
        val p = go.getComponent<Transform>()!!.translation
        return (p.x + (COLS - 1) / 2f).roundToInt() to (ROWS - 1 - p.y).roundToInt()
    }

    /** The script fills the pool with the locked cells first, then the falling piece's four. */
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
        scene.children.firstNotNullOfOrNull { findDeep(it, name) ?: it.takeIf { go -> go.name == name } }!!.getComponent()!!

    private fun visible(name: String) = text(name).gameObject!!.getComponent<UIElementComponent>()!!.visible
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
    fun Tetris_PoolScriptsSoundsAndOverlayAreGenerated() {
        assertEquals(TetrisTemplate.POOL_SIZE, named("Cell_").size)
        assertEquals(4, named("Ghost_").size)
        assertEquals(4, named("Next_").size)
        assertTrue(File(component.path).isFile)
        // A stale classpath copy once shadowed the shipped script
        assertEquals(TetrisTemplate::class.java.getResource(TetrisTemplate.SCRIPT_RESOURCE)!!.readText(), File(component.path).readText())
        assertTrue("Ghost_" in File(component.path).readText(), "the generated tetris.kts is not the TLG-30 script")
        val sfx = scene.children.filter { it.name.startsWith("Sfx") }.map { it.name to it.getComponent<AudioComponent>()!! }
        assertEquals(TetrisTemplate.SOUND_NAMES.sorted(), sfx.map { it.first }.sorted())
        sfx.forEach { (name, audio) ->
            assertFalse(audio.playOnAwake, "$name plays on start")
            assertTrue(File(audio.soundFilePath).length() > 44, "$name has no samples")
        }
        (TetrisTemplate.HUD_TEXTS + TetrisTemplate.OVERLAY_TEXTS).forEach { text(it) }
        TetrisTemplate.OVERLAY_TEXTS.forEach { assertFalse(visible(it), "$it shows before the game starts") }
        val strings = File(project.parentFile, "Assets/strings.properties").readText()
        val french = File(project.parentFile, "Assets/strings_fr.properties").readText()
        TetrisTemplate.STRINGS.keys.forEach { key ->
            assertTrue("$key=" in strings, "en $key")
            assertTrue("$key=" in french, "fr $key")
        }
        assertTrue(File(project.parentFile, "Assets/${TetrisTemplate.BLOCK_TEXTURE}").length() > 0, "no block texture")
    }

    @Test
    fun Tetris_TheBoardIsColourful() {
        val colors = (named("Backdrop_") + scene.children.filter { it.name in listOf("WallLeft", "Floor") })
            .map { it.getComponent<RenderComponent>()!!.material!! }
        assertTrue(colors.all { it.emissiveFactor.length() > 0.05f }, "backdrop and frame should glow")
        frame()
        repeat(6) { frame(SPACE); frame() }
        val pieceColors = shownCells().map { it.getComponent<RenderComponent>()!!.material!!.baseColor }.toSet()
        assertTrue(pieceColors.size >= 4, "pieces should have their own colours: $pieceColors")
        assertTrue(named("Next_").all(::shown), "the next piece is shown")
    }

    @Test
    fun Tetris_AFullGameIsPlayableWithTheKeyboard() {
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
        assertTrue(scene.children.first { it.name == "SfxClear" }.getComponent<AudioComponent>()!!.playRequested)

        var drops = 0
        while (!logs.any { "gameover" in it } && drops < 100) { frame(SPACE); frame(); drops++ }
        assertTrue(logs.any { "gameover" in it }, logs.takeLast(5).toString())
        listOf("GameOverText", "FinalScoreText", "RestartText").forEach { assertTrue(visible(it), "$it hidden at game over") }
        assertEquals(text("ScoreText").args.first(), text("FinalScoreText").args.first())
        assertEquals(number("ScoreText"), number("BestText"))
        assertTrue(scene.children.first { it.name == "SfxOver" }.getComponent<AudioComponent>()!!.playRequested)
        assertTrue(scene.children.first { it.name == "Shade" }.getComponent<Transform>()!!.translation.y > 0f, "board not dimmed")

        // The final score stays up for three seconds, then the game-over scene opens
        repeat(120) { frame() }
        assertTrue(switcher.requested.isEmpty(), switcher.requested.toString())
        repeat(80) { frame() }
        assertEquals(listOf("GameOver"), switcher.requested)

        val best = number("BestText")
        frame(R)
        assertEquals(4, shownCells().size)
        assertEquals(0, number("ScoreText"))
        TetrisTemplate.OVERLAY_TEXTS.forEach { assertFalse(visible(it), "$it still shown after restart") }
        assertEquals(best, number("BestText"))
        assertTrue(errors.isEmpty(), errors.toString())
    }

    @Test
    fun Tetris_TheGamepadMovesAndDropsThroughTheSameActions() {
        frame()
        val column = piece().minOf { it.first }
        frame(button = GamepadConstants.BUTTON_DPAD_LEFT)
        frame()
        assertEquals(column - 1, piece().minOf { it.first }, "the D-pad's left moves the piece one column")
        val locked = lockedBoard().sumOf { row -> row.count { it } }
        frame(button = GamepadConstants.BUTTON_DPAD_UP)
        frame()
        assertEquals(locked + 4, lockedBoard().sumOf { row -> row.count { it } }, "the D-pad's up hard-drops and locks the piece")
    }

    @Test
    fun Tetris_HoldingLeftRepeatsUntilTheWall() {
        frame()
        hold(LEFT, 4)
        val afterTap = piece().minOf { it.first }
        hold(LEFT, 40)
        assertEquals(0, piece().minOf { it.first }, "holding Left should slide to the wall")
        assertTrue(afterTap > 0)
    }

    @Test
    fun Tetris_RotatingAgainstTheWallKicksInsteadOfFailing() {
        frame()
        fun width(p: List<Pair<Int, Int>>) = p.maxOf { it.first } - p.minOf { it.first } + 1
        fun height(p: List<Pair<Int, Int>>) = p.maxOf { it.second } - p.minOf { it.second } + 1
        // Play pieces until one stands taller than wide (every piece but O), push it to the wall and turn it back
        var tall = false
        while (!tall) {
            for (turn in 0 until 4) {
                if (height(piece()) > width(piece())) { tall = true; break }
                frame(UP); frame()
            }
            if (!tall) { frame(SPACE); frame() }
        }
        hold(RIGHT, 40)
        assertEquals(COLS - 1, piece().maxOf { it.first })
        frame(Z); frame()
        val after = piece()
        assertTrue(width(after) > height(after), "rotation at the wall failed: $after")
        assertTrue(after.all { it.first in 0 until COLS })
    }

    @Test
    fun Tetris_APieceOnTheGroundWaitsBeforeLocking_HardDropLocksAtOnce() {
        frame()
        hold(DOWN, 45) // soft drop to the floor
        assertEquals(ROWS - 1, piece().maxOf { it.second })
        assertEquals(4, shownCells().size, "locked before the lock delay")
        repeat(40) { frame() }
        assertEquals(8, shownCells().size, "not locked after the lock delay")
        assertTrue(number("ScoreText") > 0, "soft drop scores a point per row")
        frame(SPACE)
        assertEquals(12, shownCells().size)
        assertTrue(scene.children.first { it.name == "SfxLock" }.getComponent<AudioComponent>()!!.playRequested)
    }

    @Test
    fun Tetris_PauseFreezesTheGame() {
        frame()
        frame(P)
        assertTrue(visible("PausedText"))
        val start = piece()
        repeat(180) { frame() }
        assertEquals(start, piece(), "the piece fell while paused")
        frame(SPACE)
        assertEquals(4, shownCells().size, "hard drop worked while paused")
        frame(P)
        assertFalse(visible("PausedText"))
        repeat(120) { frame() }
        assertNotEquals(start, piece())
    }

    @Test
    fun Tetris_GhostShowsWhereTheHardDropLands() {
        frame()
        val ghost = named("Ghost_").filter(::shown).map(::cellOf).sortedBy { it.first }
        assertEquals(4, ghost.size)
        frame(SPACE)
        assertEquals(ghost.toSet(), shownCells().take(4).map(::cellOf).toSet())
    }
}
