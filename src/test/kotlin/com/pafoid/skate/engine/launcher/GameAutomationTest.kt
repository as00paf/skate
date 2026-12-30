package com.pafoid.skate.engine.launcher

import com.pafoid.skate.editor.operations.PlayLogs
import com.pafoid.skate.editor.operations.PlayTracks
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionKind
import com.pafoid.skate.engine.input.InputMappings
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.NoInputBackend
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.ProjectContext
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.TimeUnit

class GameAutomationTest {

    private fun config(dir: File, seconds: Double = 1.0, input: InputTimeline? = null) =
        GameAutomationConfig(seconds, null, false, null, null, input, File(dir, "out/log.jsonl"), File(dir, "out/frames.txt"))

    @Test
    fun Parse_ReadsTheFileTheEditorWrites(@TempDir dir: File) {
        val timeline = InputTimeline.parse("""[{"t": 0.5, "action": "steer", "value": -0.5}, {"t": 1, "action": "jump", "tap": true}]""")
        val written = GameAutomationConfig(
            12.0, "Level1", true, 800, 600, timeline, File(dir, "log.jsonl"), File(dir, "frames.txt"),
        ).toJson()

        val config = GameAutomationConfig.parse(written)

        assertEquals(12.0, config.seconds)
        assertEquals("Level1", config.scene)
        assertTrue(config.hidden)
        assertEquals(800 to 600, config.width to config.height)
        assertEquals(timeline, config.input)
        assertEquals(File(dir, "log.jsonl").absolutePath, config.logFile.path)
        assertEquals(File(dir, "frames.txt").absolutePath, config.frameTimesFile.path)
    }

    @Test
    fun Parse_DefaultsKeepTheProjectsWindowAndScene(@TempDir dir: File) {
        val written = GameAutomationConfig(5.0, null, false, null, null, null, File(dir, "a"), File(dir, "b")).toJson()
        val config = GameAutomationConfig.parse(written)

        assertNull(config.scene)
        assertFalse(config.hidden)
        assertNull(config.input, "an empty input array plays nothing")
        assertEquals(1920 to 1080, config.windowSize(1920, 1080))
        assertTrue(config.fullscreen(project = true), "without a size the project's fullscreen stays")
    }

    @Test
    fun WindowSize_ASizeOrHiddenWindowIsAlwaysWindowed() {
        val base = GameAutomationConfig(1.0, null, false, 800, null, null, File("a"), File("b"))
        assertEquals(800 to 1080, base.windowSize(1920, 1080), "a null height keeps the project's")
        assertFalse(base.fullscreen(project = true))
        assertFalse(base.copy(width = null, hidden = true).fullscreen(project = true))
        assertFalse(base.copy(width = null).fullscreen(project = false))
    }

    @Test
    fun Fullscreen_NewProjectIsFullscreenButAPlayWithAWidthStaysWindowed() {
        val project = Project(name = "Game", projectPath = "g", defaultScene = "s", scenesPath = listOf())
        assertTrue(project.fullscreen, "a new project exports fullscreen")
        val play = GameAutomationConfig(1.0, null, false, 1280, null, null, File("a"), File("b"))
        assertFalse(play.fullscreen(project.fullscreen), "--width plays windowed")
        assertTrue(play.copy(width = null).fullscreen(project.fullscreen), "without a size it stays fullscreen")
    }

    @Test
    fun Parse_RejectsWhatTheGameCannotRun() {
        fun fails(json: String, fragment: String) {
            val e = assertThrows(IllegalArgumentException::class.java) { GameAutomationConfig.parse(json) }
            assertTrue(e.message.orFail().contains(fragment), "'${e.message}' should name $fragment")
        }
        val ok = """"logFile": "l", "frameTimesFile": "f""""
        fails("""{"version": 2, "seconds": 1, $ok}""", "version")
        fails("""{"seconds": 1, $ok}""", "version")
        fails("""{"version": 1, $ok}""", "seconds")
        fails("""{"version": 1, "seconds": 0, $ok}""", "seconds")
        fails("""{"version": 1, "seconds": 1, "window": "minimized", $ok}""", "window")
        fails("""{"version": 1, "seconds": 1, "width": 0, $ok}""", "width")
        fails("""{"version": 1, "seconds": 1, "input": {"t": 1}, $ok}""", "input")
        fails("""{"version": 1, "seconds": 1, "input": [{"t": 1, "action": "a", "oops": 1, "tap": true}], $ok}""", "oops")
        fails("""{"version": 1, "seconds": 1, "frameTimesFile": "f"}""", "logFile")
        fails("""[1]""", "JSON object")
        fails("""{nope""", "JSON")
    }

    @Test
    fun FromEnvironment_NullWithoutTheVariable() {
        assertNull(GameAutomationConfig.fromEnvironment(emptyMap()))
        assertNull(GameAutomationConfig.fromEnvironment(mapOf(GameAutomationConfig.ENV to " ")))
        assertEquals("SKATE_PLAY_AUTOMATION", GameAutomationConfig.ENV)
    }

    @Test
    fun ScenePath_MatchesThePackedSceneFileName() {
        val scenes = listOf("Assets/Scenes/Main.scene", "Assets\\Scenes\\Level1.scene")
        assertEquals("Assets\\Scenes\\Level1.scene", GameAutomationConfig.scenePath("level1", scenes))
        assertEquals("Assets/Scenes/Main.scene", GameAutomationConfig.scenePath("Main", scenes))
        assertNull(GameAutomationConfig.scenePath("Missing", scenes))
    }

    @Test
    fun Parse_ReadsTheTrackedEntities(@TempDir dir: File) {
        val written = GameAutomationConfig(
            5.0, null, false, null, null, null, File(dir, "a"), File(dir, "b"),
            listOf("Player", "Level/Ball"), File(dir, "tracked.json"),
        ).toJson()

        val config = GameAutomationConfig.parse(written)

        assertEquals(listOf("Player", "Level/Ball"), config.track)
        assertEquals(File(dir, "tracked.json").absolutePath, config.trackFile.orFail().path)
        val plain = GameAutomationConfig(5.0, null, false, null, null, null, File(dir, "a"), File(dir, "b")).toJson()
        val untracked = GameAutomationConfig.parse(plain)
        assertEquals(emptyList<String>(), untracked.track)
        assertNull(untracked.trackFile)
    }

    @Test
    fun Parse_ReadsTheSaveFolder(@TempDir dir: File) {
        val saves = File(dir, "out/Saves")
        fun automation(savesDir: File?) = GameAutomationConfig(
            5.0, null, false, null, null, null, File(dir, "a"), File(dir, "b"), savesDir = savesDir,
        ).toJson()

        assertEquals(saves.absolutePath, GameAutomationConfig.parse(automation(saves)).savesDir.orFail().path)
        assertNull(GameAutomationConfig.parse(automation(null)).savesDir)
    }

    @Test
    fun Frame_WritesTheTrackedPositionsOnce_AtTheCloseFrame(@TempDir dir: File) {
        val logger = LoggerService().apply { consoleSink = { _, _ -> } }
        val trackFile = File(dir, "out/tracked.json")
        var now = 0.0
        val automation = GameAutomation(
            config(dir, seconds = 0.05).copy(track = listOf("Mover", "Gone"), trackFile = trackFile),
            logger,
            clock = { now },
        ).also { it.start() }
        var x = 0f
        var closedAt: Float? = null
        repeat(6) {
            val positionOf = { path: String -> if (path == "Mover") Vector3f(x, 1f, -2f) else null }
            automation.frame(1f / 60, {}, { emptyList() }, positionOf) { closedAt = x }
            assertEquals(closedAt != null, trackFile.isFile, "written with the close request, not before")
            now += 1.0 / 60
            x += 1f
        }
        automation.finish()

        val tracked = PlayTracks.read(trackFile, listOf("Mover", "Gone", "Never"))
        assertEquals(3f, closedAt, "the close frame is the first at or past 0.05 s")
        assertEquals(3.0 / 60, tracked.seconds.orFail(), 1e-9)
        val mover = tracked.positions.getValue("Mover").jsonArray.map { it.jsonPrimitive.double }
        assertEquals(listOf(3.0, 1.0, -2.0), mover)
        assertEquals(JsonNull, tracked.positions.getValue("Gone"))
        assertEquals(JsonNull, tracked.positions.getValue("Never"), "a path the game did not report")
    }

    @Test
    fun Frame_APositionThatThrows_IsNullAndTheGameStillCloses(@TempDir dir: File) {
        val logger = LoggerService().apply { consoleSink = { _, _ -> } }
        val trackFile = File(dir, "tracked.json")
        var now = 0.0
        val tracking = config(dir, seconds = 0.01).copy(track = listOf("A"), trackFile = trackFile)
        val automation = GameAutomation(tracking, logger, clock = { now })
        automation.start()
        var closes = 0
        repeat(3) {
            automation.frame(0.02f, {}, { emptyList() }, positionOf = { error("no scene") }) { closes++ }
            now += 0.02
        }
        automation.finish()

        assertEquals(1, closes)
        assertEquals(JsonNull, PlayTracks.read(trackFile, listOf("A")).positions.getValue("A"))
    }

    @Test
    fun WorldPosition_FollowsTheEntityPath_LiveEntitiesOnly() {
        val scene = Scene("Level")
        val parent = GameObject("Level").addComponent(Transform())
        val ball = GameObject("Ball").addComponent(Transform())
        parent.addChild(ball)
        scene.addChild(parent)
        ball.requireComponent<Transform>().worldMatrix.translation(1f, 2f, 3f)
        val dead = GameObject("Dead").addComponent(Transform()).also { scene.addChild(it) }
        dead.isDead = true

        assertEquals(Vector3f(1f, 2f, 3f), GameAutomation.worldPosition(scene, "Level/Ball"))
        assertNull(GameAutomation.worldPosition(scene, "Level/Nope"))
        assertNull(GameAutomation.worldPosition(scene, "Dead"))
        assertNull(GameAutomation.worldPosition(scene, ""), "the scene itself is not an entity")
    }

    @Test
    fun HeadlessRun_AcknowledgesPlaysTheTimelineWritesFrameTimesAndQuits(@TempDir dir: File) {
        val logger = LoggerService().apply { consoleSink = { _, _ -> } }
        logger.logGame("before the automation started")
        val input = inputSystem(logger)
        val timeline = InputTimeline.parse("""[{"t": 0, "action": "steer", "value": -0.5}, {"t": 0, "action": "nope", "tap": true}]""")
        var now = 100.0
        val automation = GameAutomation(config(dir, seconds = 0.05, input = timeline), logger, clock = { now })

        automation.start()
        assertTrue(automation.config.logFile.isFile, "the log file is the acknowledgement")
        assertTrue(automation.config.frameTimesFile.isFile)

        var closes = 0
        val steer = ArrayList<Float>()
        val dts = listOf(0f, 1f / 60, 1f / 60, 1f / 60, 1f / 60, 1f / 60)
        for (dt in dts) {
            now += dt
            automation.frame(dt, { input.playTimeline(it) }, { it.unknownActions(input.actionMap) }) { closes++ }
            input.update(dt)
            steer += input.reader.actionValue("steer")
        }
        logger.logGame("a game error", LoggerService.LogLevel.ERROR)
        automation.finish()

        assertEquals(List(dts.size) { -0.5f }, steer, "the timeline plays from the first frame")
        assertEquals(listOf("nope"), automation.unknownActions)
        assertEquals(1, closes, "the close is requested once, ${0.05} s after the first frame")
        assertTrue(automation.closing)

        val frames = automation.config.frameTimesFile.readLines()
        assertEquals(dts.size, frames.size)
        assertEquals("0.000", frames.first())
        assertEquals(dts.size - 1, PlayLogs.frameTimes(frames.joinToString("\n")).size, "the editor reads every frame after the first")
        assertEquals(16.667, frames[1].toDouble(), 1e-9)

        val entries = PlayLogs.parse(automation.config.logFile.readText())
        val messages = entries.map { it.message }
        assertTrue("before the automation started" in messages, "entries logged before start are copied")
        assertTrue(messages.any { it.contains("nope") }, "unknown timeline actions are warned")
        assertTrue(messages.any { it.contains("quitting") })
        assertEquals("ERROR", entries.single { it.message == "a game error" }.level)
        assertEquals("game", entries.single { it.message == "a game error" }.source)
        assertEquals(messages.size, messages.distinct().size, "each entry is written once")
        assertTrue(entries.none { it.isCrash })
    }

    @Test
    fun Guard_LogsAnUncaughtExceptionAsTheCrash_AndExitsNonZero(@TempDir dir: File) {
        val logger = LoggerService().apply { consoleSink = { _, _ -> } }
        val automation = GameAutomation(config(dir), logger).also { it.start() }
        val handler = Thread.getDefaultUncaughtExceptionHandler()
        var exitCode: Int? = null

        GameAutomation.guard(automation, exit = { exitCode = it }) {
            logger.logGame("loading")
            throw IllegalStateException("boom")
        }

        assertEquals(GameAutomation.CRASH_EXIT_CODE, exitCode)
        assertNotEquals(0, exitCode)
        assertEquals(handler, Thread.getDefaultUncaughtExceptionHandler(), "the handler is restored")
        val entries = PlayLogs.parse(automation.config.logFile.readText())
        assertEquals("loading", entries.first().message)
        val crash = entries.single { it.isCrash }
        assertEquals("ERROR", crash.level)
        assertTrue(crash.message.contains("boom"))
        assertTrue(crash.stack.orFail().contains("GameAutomationTest"))
        assertTrue(PlayLogs.crashReport(exitCode, entries, "", null).contains("boom"))
    }

    @Test
    fun Guard_WithoutAutomationRunsTheGameAsItIs() {
        var ran = false
        GameAutomation.guard(null, exit = { error("no exit without automation") }) { ran = true }
        assertTrue(ran)
        assertThrows(IllegalStateException::class.java) { GameAutomation.guard(null) { throw IllegalStateException("as before") } }
    }

    @Test
    fun ChildProcess_CrashExitsNonZero_WithTheCrashInTheLog(@TempDir dir: File) {
        val auto = File(dir, "automation.json").apply {
            val automation = GameAutomationConfig(
                5.0, null, true, null, null, null, File(dir, "log.jsonl"), File(dir, "frames.txt"),
            )
            writeText(automation.toJson())
        }
        val java = File(System.getProperty("java.home"), "bin/" + if (File.separatorChar == '\\') "java.exe" else "java")
        val process = ProcessBuilder(java.path, "-cp", System.getProperty("java.class.path"), GameAutomationCrashProbe::class.java.name)
            .redirectErrorStream(true)
            .apply { environment()[GameAutomationConfig.ENV] = auto.absolutePath }
            .start()
        val output = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(60, TimeUnit.SECONDS), "the probe ends")

        assertEquals(GameAutomation.CRASH_EXIT_CODE, process.exitValue(), output)
        val entries = PlayLogs.parse(File(dir, "log.jsonl").readText())
        assertEquals("probe started", entries.first().message)
        assertTrue(entries.single { it.isCrash }.message.contains("probe crash"), output)
        assertEquals(listOf("0.000"), File(dir, "frames.txt").readLines())
    }

    @Test
    fun `action names are checked after the first engine update loads the project's actions`(@TempDir dir: File) {
        val logger = LoggerService().apply { consoleSink = { _, _ -> } }
        var packOpen = false
        val input = inputSystem(logger) { packOpen }
        packOpen = true
        val timeline = InputTimeline.parse(
            """[{"t": 0, "action": "steer", "value": 1}, {"t": 0, "action": "nope", "tap": true}]""",
        )
        val automation = GameAutomation(config(dir, seconds = 10.0, input = timeline), logger, clock = { 0.0 })
        automation.start()
        val before = timeline.unknownActions(input.actionMap)
        assertTrue("steer" in before, "steer is not defined before the first update")

        repeat(3) {
            automation.frame(1f / 60, { input.playTimeline(it) }, { it.unknownActions(input.actionMap) }) {}
            input.update(1f / 60)
        }
        automation.finish()

        assertEquals(listOf("nope"), automation.unknownActions, "steer is the project's, defined by the first update")
        val warnings = logger.logs.filter { it.level == LoggerService.LogLevel.WARN && "does not define" in it.message }
        val expected = "The input timeline names actions this game does not define: nope"
        assertEquals(listOf(expected), warnings.map { it.message })
        assertEquals(1f, input.reader.actionValue("steer"), "the timeline plays the project's action")
    }

    @Test
    fun `actions the game defines frames after the timeline started are not warned`(@TempDir dir: File) {
        val logger = LoggerService().apply { consoleSink = { _, _ -> } }
        val timeline = InputTimeline.parse("""[{"t": 0, "action": "cb.tuck", "press": true}]""")
        var now = 0.0
        val automation = GameAutomation(config(dir, seconds = 0.1, input = timeline), logger, clock = { now })
        automation.start()
        var frame = 0
        var asked = 0
        repeat(10) {
            frame++
            automation.frame(1f / 60, {}, { asked++; if (frame < 5) listOf("cb.tuck") else emptyList() }) {}
            now += 1.0 / 60
        }
        automation.finish()

        assertEquals(emptyList<String>(), automation.unknownActions)
        assertEquals(4, asked, "asked from the second frame until every action is defined, then no more")
        assertTrue(logger.logs.none { "does not define" in it.message }, logger.logs.map { it.message }.toString())
    }

    @Test
    fun Frame_WhileTheSplashHoldsTheGame_StartsNothingAndCountsNoTime(@TempDir dir: File) {
        val logger = LoggerService().apply { consoleSink = { _, _ -> } }
        val timeline = InputTimeline.parse("""[{"t": 0, "action": "steer", "value": 1}]""")
        var now = 0.0
        var held = true
        val config = config(dir, seconds = 1.0, input = timeline)
        val automation = GameAutomation(config, logger, clock = { now }, isHeld = { held }).also { it.start() }
        var plays = 0
        var closes = 0
        fun frame() = automation.frame(0.5f, { plays++ }, { emptyList() }) { closes++ }

        repeat(4) {
            frame()
            now += 0.5
        }
        assertEquals(0 to 0, plays to closes)
        held = false
        frame()
        now += 0.5
        frame()
        assertEquals(1 to 0, plays to closes, "the timeline and the play time start after the splash")
        now += 0.5
        frame()
        automation.finish()

        assertEquals(1 to 1, plays to closes)
        assertEquals(3, automation.config.frameTimesFile.readLines().size, "only the frames of play are measured")
    }

    @Test
    fun `actions still undefined when the run ends are warned once`(@TempDir dir: File) {
        val logger = LoggerService().apply { consoleSink = { _, _ -> } }
        val timeline = InputTimeline.parse("""[{"t": 0, "action": "nope", "tap": true}]""")
        var now = 0.0
        val automation = GameAutomation(config(dir, seconds = 0.05, input = timeline), logger, clock = { now })
        automation.start()
        repeat(6) {
            automation.frame(1f / 60, {}, { listOf("nope") }) {}
            now += 1.0 / 60
        }
        automation.finish()

        val warnings = logger.logs.filter { "does not define" in it.message }.map { it.message }
        assertEquals(listOf("The input timeline names actions this game does not define: nope"), warnings)
        assertTrue(PlayLogs.parse(automation.config.logFile.readText()).any { "does not define: nope" in it.message })
    }

    private fun inputSystem(logger: LoggerService, readable: () -> Boolean = { true }): InputSystem {
        val path = "Assets/Data/input.actions.json"
        val set = ProjectActionSet(
            contexts = listOf(ProjectContext("vehicle", activeAtStart = true)),
            actions = listOf(
                ProjectAction("steer", context = "vehicle", kind = ActionKind.AXIS,
                    defaults = listOf(ActionBinding.Key(Keys.A, -1f), ActionBinding.Key(Keys.D, 1f))),
            ),
        )
        return InputSystem(InputProvider(logger, NoInputBackend), EventSystem(), readText = { if (it == path && readable()) set.toJson() else null })
            .also { it.init(Scene("Test").also { s -> s.isRunning = true }); it.mappings = InputMappings(actionsPath = path) }
    }
}

object GameAutomationCrashProbe {
    @JvmStatic
    fun main(args: Array<String>) {
        val logger = LoggerService().apply { consoleSink = { _, _ -> } }
        val automation = GameAutomation(GameAutomationConfig.fromEnvironment().orFail(), logger).also { it.start() }
        GameAutomation.guard(automation) {
            logger.logGame("probe started")
            automation.frame(0f, {}, { emptyList() }) {}
            throw IllegalStateException("probe crash")
        }
    }
}
