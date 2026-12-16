package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.render.capture.RunCapture
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

/** `project.play`'s pure parts: the automation file, log and crash reading, frame rates, shot times, the video sequence and build lookup. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PlayAutomationTest {
    private val dir = createTempDirectory("skate-play-auto").toFile()

    @AfterAll
    fun cleanup() {
        dir.deleteRecursively()
    }

    @Test
    fun AutomationFile_HoldsEveryFieldThePlayerReads_AndTheTimelineReadsBack() {
        val timeline = InputTimeline.parse("""{"t": 1.5, "action": "Jump", "tap": true}
{"t": 2, "action": "Steer", "value": -0.5}
{"t": 3, "action": "Boost", "press": true}""")
        val json = Json.parseToJsonElement(
            PlayAutomation(12.0, "Level1", true, 800, 600, timeline, File(dir, "log.jsonl"), File(dir, "frames.txt")).toJson(),
        ).jsonObject
        assertEquals(PlayAutomation.VERSION.toString(), json["version"]!!.jsonPrimitive.content)
        assertEquals("12.0", json["seconds"]!!.jsonPrimitive.content)
        assertEquals("Level1", json["scene"]!!.jsonPrimitive.content)
        assertEquals("hidden", json["window"]!!.jsonPrimitive.content)
        assertEquals("800" to "600", json["width"]!!.jsonPrimitive.content to json["height"]!!.jsonPrimitive.content)
        assertEquals(File(dir, "log.jsonl").absolutePath, json["logFile"]!!.jsonPrimitive.content)
        assertEquals(File(dir, "frames.txt").absolutePath, json["frameTimesFile"]!!.jsonPrimitive.content)
        assertEquals(timeline, InputTimeline.parse(json["input"]!!.jsonArray.toString()), "the player parses the same timeline")

        val plain = Json.parseToJsonElement(PlayAutomation(5.0, null, false, null, null, null, File("a"), File("b")).toJson()).jsonObject
        assertEquals(JsonNull, plain["scene"])
        assertEquals("visible", plain["window"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, plain["width"])
        assertEquals(0, plain["input"]!!.jsonArray.size)
    }

    @Test
    fun CaptureEnvironment_UsesTheRunCaptureVariables_AndItsShotNames() {
        val env = PlayAutomation.captureEnvironment(dir, listOf(2.5, 10.0), 30)
        assertEquals(dir.absolutePath, env[RunCapture.ENV_DIR])
        assertEquals("2.5,10", env[RunCapture.ENV_SHOTS])
        assertEquals("30", env[RunCapture.ENV_FPS])
        assertEquals(setOf(RunCapture.ENV_DIR), PlayAutomation.captureEnvironment(dir, emptyList(), 0).keys)
        assertEquals("shot-2.5s.png", PlayAutomation.shotFile(dir, 2.5).name)
        assertEquals("shot-10s.png", PlayAutomation.shotFile(dir, 10.0).name)
    }

    @Test
    fun Logs_ReadJsonLines_AndKeepOtherLinesAsInfo() {
        val entries = PlayLogs.parse("""{"t": 0.5, "level": "warn", "source": "engine", "message": "slow"}

{"t": 1, "level": "ERROR", "source": "game", "message": "boom", "stack": "at A"}
not json""")
        assertEquals(listOf("WARN", "ERROR", "INFO"), entries.map { it.level })
        assertEquals("at A", entries[1].stack)
        assertEquals("not json", entries[2].message)
        assertEquals(0.5, entries[0].seconds)
    }

    @Test
    fun StderrMessages_GroupStackLines_AndSplitJvmWarnings() {
        val (errors, warnings) = PlayLogs.stderrMessages(
            "Could not load Level1: missing\njava.io.IOException: missing\n\tat A.b(A.kt:1)\nCaused by: X\n\t... 3 more\nWARNING: A restricted method\n",
        )
        assertEquals(listOf("Could not load Level1: missing", "java.io.IOException: missing"), errors)
        assertEquals(listOf("WARNING: A restricted method"), warnings)
    }

    @Test
    fun CrashReport_PrefersThePlayersCrashEntry_ThenTheUncaughtException_ThenTheJvmErrorFile() {
        val crash = PlayLogEntry(2.0, "ERROR", PlayLogEntry.CRASH_SOURCE, "NullPointerException", "at Game.update")
        assertEquals("NullPointerException\nat Game.update", PlayLogs.crashReport(1, listOf(crash), "ignored", null))

        val stderr = "loading\nException in thread \"main\" java.lang.IllegalStateException: bad\n\tat Main.main(Main.kt:3)\n"
        assertEquals("Exception in thread \"main\" java.lang.IllegalStateException: bad\n\tat Main.main(Main.kt:3)", PlayLogs.crashReport(1, emptyList(), stderr, null))

        val hsErr = File(dir, "hs_err_pid42.log").apply { writeText("#\n# EXCEPTION_ACCESS_VIOLATION\nregisters\n") }
        val fatal = PlayLogs.crashReport(-1, emptyList(), "", hsErr)
        assertTrue(fatal.startsWith("The JVM crashed (fatal error, hs_err_pid42.log)") && "EXCEPTION_ACCESS_VIOLATION" in fatal, fatal)
        assertEquals(hsErr, GameBuilds.hsErrFile(dir, 0))
        assertNull(GameBuilds.hsErrFile(dir, hsErr.lastModified() + 10_000), "an older file is not this run's")

        assertEquals("The game exited with code 3\nlast line", PlayLogs.crashReport(3, emptyList(), "last line\n", null))
    }

    @Test
    fun Fps_AveragesFrameTimes_AndTheOnePercentLowIsTheSlowestFrames() {
        val frames = PlayLogs.frameTimes("0\n16.0\n16.0\nbad\n-1\n" + "16.0\n".repeat(97) + "50.0\n")
        assertEquals(100, frames.size, "zero, negative and unreadable lines are skipped")
        val (avg, low) = PlayLogs.fps(frames)!!
        assertEquals(Math.round(100 * 1000.0 / (99 * 16 + 50) * 10) / 10.0, avg)
        assertEquals(20.0, low)
        assertNull(PlayLogs.fps(emptyList()))
    }

    @Test
    fun ShotTimes_MergeAtAndEvery_UpToTheEnd() {
        assertEquals(listOf(1.0, 2.5, 5.0, 10.0), PlayCaptures.shotTimes(listOf(2.5, 1.0, 5.0), 5.0, 12.0))
        assertEquals(listOf(0.1, 0.2, 0.3), PlayCaptures.shotTimes(emptyList(), 0.1, 0.3), "no float drift drops the last one")
        assertEquals(listOf(2.5, 0.0), PlayCaptures.parseTimes("shotAt", "2.5, 0"), "in order given; shotTimes sorts")
        assertThrows(OpFailure::class.java) { PlayCaptures.parseTimes("shotAt", "1,-2") }
        assertThrows(OpFailure::class.java) { PlayCaptures.parseTimes("shotAt", " , ") }
    }

    @Test
    fun Sequence_HoldsEachFrameUntilTheNext_AtAConstantRate() {
        val frames = File(dir, "seq-src/frames").apply { mkdirs() }
        listOf(0L, 40L, 200L).forEach { File(frames, "frame-%07d.jpg".format(it)).writeText("f$it") }
        File(frames, "other.txt").writeText("x")
        val found = PlayCaptures.videoFrames(frames)
        assertEquals(listOf(0L, 40L, 200L), found.map { it.first })

        val out = File(dir, "seq-out")
        // 10 fps over 200 ms: 0, 100, 200 ms show frames 0 (held), 40 and 200.
        assertEquals(3, PlayCaptures.writeSequence(found, 10, out))
        assertEquals(listOf("f0", "f40", "f200"), (0..2).map { File(out, PlayCaptures.SEQUENCE_PATTERN.format(it)).readText() })
        assertEquals(0, PlayCaptures.writeSequence(emptyList(), 10, File(dir, "none")))
        assertEquals(listOf(1, 5, 9), PlayCaptures.spread((1..9).toList(), 3))
    }

    @Test
    fun Launch_FindsTheGameInABuild() {
        val java = File("java")
        val build = File(dir, "build").apply { mkdirs() }
        File(build, "run-game.bat").writeText("")
        assertThrows(OpFailure::class.java) { GameBuilds.launch(build, java, windows = false) }

        File(build, "Other.jar").writeText("")
        assertEquals(listOf("java", "-jar", File(build, "Other.jar").absolutePath), GameBuilds.launch(build, java, windows = false).command)
        File(build, GameBuilds.GAME_JAR).writeText("")
        val jar = GameBuilds.launch(build, java, windows = false)
        assertEquals(listOf("java", "-jar", File(build, GameBuilds.GAME_JAR).absolutePath), jar.command, "skate-game.jar wins over another jar")
        assertEquals(build.absoluteFile, jar.workDir)

        File(build, "Game.exe").writeText("")
        assertEquals(listOf(File(build, "Game.exe").absolutePath), GameBuilds.launch(build, java, windows = true).command, "a jpackage exe brings its own Java")
        assertEquals("java", GameBuilds.launch(build, java, windows = false).command.first(), "no exe off Windows")

        assertEquals(listOf("java", "-jar", File(build, "Other.jar").absolutePath), GameBuilds.launch(File(build, "Other.jar"), java).command)
        assertThrows(OpFailure::class.java) { GameBuilds.launch(File(build, "run-game.bat"), java) }
        assertThrows(OpFailure::class.java) { GameBuilds.launch(File(dir, "missing"), java) }
    }

    @Test
    fun HostTarget_FollowsTheOs() {
        assertEquals("WINDOWS", PlayOps.hostTarget("Windows 11").name)
        assertEquals("MACOS", PlayOps.hostTarget("Mac OS X").name)
        assertEquals("LINUX", PlayOps.hostTarget("Linux").name)
    }
}
