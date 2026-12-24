package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.events.ActionEvent
import com.pafoid.skate.engine.events.ActionPhase
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionKind
import com.pafoid.skate.engine.input.InputMappings
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.NoInputBackend
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.ProjectContext
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** A timeline file drives a project's actions through the input system with no window or device. */
class InputSystemTimelineTest {
    private val path = "Assets/Data/input.actions.json"
    private val set = ProjectActionSet(
        contexts = listOf(ProjectContext("vehicle", activeAtStart = true)),
        actions = listOf(
            ProjectAction("steer", context = "vehicle", kind = ActionKind.AXIS,
                defaults = listOf(ActionBinding.Key(Keys.A, -1f), ActionBinding.Key(Keys.D, 1f))),
            ProjectAction("jump", defaults = listOf(ActionBinding.Key(Keys.SPACE)), events = true),
        ),
    )
    private val events = EventSystem()
    private val scene = Scene("Test").also { it.isRunning = true }
    private val system = InputSystem(InputProvider(LoggerService(), NoInputBackend), events, readText = { if (it == path) set.toJson() else null })
        .also { it.init(scene); it.mappings = InputMappings(actionsPath = path) }

    @Test
    fun InputSystem_TimelineFileDrivesProjectActionsHeadless(@TempDir dir: File) {
        val file = File(dir, "drive.jsonl").apply {
            writeText(
                """
                {"frame": 0,  "action": "steer", "value": -0.5}
                {"frame": 3,  "action": "jump",  "press": true}
                {"frame": 5,  "action": "jump",  "press": false}
                {"t": 0.1,    "action": "steer", "value": 0}
                """.trimIndent()
            )
        }
        val published = ArrayList<Pair<Int, ActionPhase>>()
        var frame = 0
        events.subscribe<ActionEvent> { if (it.action == "jump") published.add(frame to it.phase) }

        assertEquals(emptyList<String>(), system.playTimeline(InputTimeline.parse(file.readText())))
        val steer = ArrayList<Float>()
        val jumpPresses = ArrayList<Int>()
        while (frame < 10) {
            system.update(1f / 60f)
            steer.add(system.reader.actionValue("steer"))
            if (system.reader.wasActionPressed("jump")) jumpPresses.add(frame)
            frame++
        }

        assertEquals(List(6) { -0.5f } + List(4) { 0f }, steer)
        assertEquals(listOf(3), jumpPresses)
        assertEquals(listOf(3 to ActionPhase.STARTED, 5 to ActionPhase.CANCELED), published)
        assertTrue(system.timeline.orFail().isFinished)
    }

    @Test
    fun InputSystem_PlayTimelineReportsUnknownActionsAndStopLetsGo() {
        val unknown = system.playTimeline(InputTimeline.parse("""[{"frame":0,"action":"jump","press":true},{"frame":0,"action":"fly","tap":true}]"""))
        assertEquals(listOf("fly"), unknown)
        system.update(1f / 60f)
        assertTrue(system.reader.isActionDown("jump"))

        system.stopTimeline()
        system.update(1f / 60f)
        assertEquals(0f, system.reader.actionValue("jump"))
        assertNull(system.timeline)
    }

    @Test
    fun InputSystem_RecordingReplaysAsTheSameActionStream() {
        val source = InputTimeline.parse(
            """
            {"frame": 1, "action": "steer", "value": 0.75}
            {"frame": 2, "action": "jump",  "tap": true}
            {"frame": 4, "action": "steer", "value": -1}
            {"frame": 6, "action": "jump",  "press": true}
            {"frame": 8, "action": "steer", "value": 0}
            """.trimIndent()
        )
        fun run(): List<Triple<Float, Boolean, Boolean>> = List(10) {
            system.update(1f / 60f)
            val r = system.reader
            Triple(r.actionValue("steer"), r.isActionDown("jump"), r.wasActionPressed("jump"))
        }

        system.playTimeline(source)
        system.recording.start()
        val recorded = run()
        val take = system.recording.stop().orFail().toTimeline()
        assertNull(system.recording.recorder)

        system.playTimeline(InputTimeline.parse(take.toJsonl()))
        assertEquals(recorded, run())
        assertEquals(listOf("steer", "jump"), take.events.map { it.action }.distinct(), "only actions that changed")
    }

    @Test
    fun InputSystem_LongFirstFrameKeepsPressAndReleaseOnSeparateFrames() {
        system.playTimeline(
            InputTimeline.parse(
                """
                {"t": 1.0, "action": "jump", "press": true}
                {"t": 1.2, "action": "jump", "press": false}
                """.trimIndent()
            )
        )
        val presses = ArrayList<Int>()
        val down = ArrayList<Int>()
        for (frame in 0 until 120) {
            system.update(if (frame == 0) 5.3f else 1f / 60f)
            if (system.reader.wasActionPressed("jump")) presses.add(frame)
            if (system.reader.isActionDown("jump")) down.add(frame)
        }

        assertEquals(1, presses.size, "one press")
        assertEquals(presses.first() until presses.first() + 12, down.first()..down.last(), "held 0.2 s (12 frames)")
        assertEquals(12, down.size)
        assertTrue(system.timeline.orFail().isFinished)
    }

    @Test
    fun InputSystem_SimulatedStepCapsLongFrames() {
        assertEquals(1f / 60f, InputSystem.simulatedStep(1f / 60f, InputSystem.DEFAULT_MAX_TIMELINE_STEP))
        val max = InputSystem.DEFAULT_MAX_TIMELINE_STEP
        assertEquals(max, InputSystem.simulatedStep(5.3f, max))
        assertEquals(0f, InputSystem.simulatedStep(-1f, 0.1f))
        assertEquals(0f, InputSystem.simulatedStep(0.5f, -1f))
    }

    private fun play(vararg lines: String) = system.playTimeline(InputTimeline.parse(lines.joinToString("\n")))

    private fun <T> frames(count: Int, read: () -> T): List<T> = List(count) {
        system.update(1f / 60f)
        read()
    }

    @Test
    fun InputSystem_RawKeysPressTheActionsBoundToThem() {
        val reader = system.reader
        play(
            """{"frame": 1, "code": "key.space", "press": true}""",
            """{"frame": 3, "code": "key.space", "press": false}""",
            """{"frame": 3, "code": "key.a", "tap": true}""",
        )
        reader.wasActionPressed("jump")

        val seen = frames(5) {
            listOf(reader.isActionDown("jump"), reader.wasActionPressed("jump"), reader.wasKeyPressed(Keys.SPACE)) to
                reader.actionValue("steer")
        }

        val up = listOf(false, false, false)
        assertEquals(listOf(up, listOf(true, true, true), listOf(true, false, false), up, up), seen.map { it.first })
        assertEquals(listOf(0f, 0f, 0f, -1f, 0f), seen.map { it.second })
    }

    @Test
    fun InputSystem_RawGamepadPressesConnectThePadsUntilTheTimelineStops() {
        play(
            """{"frame": 0, "code": "axis.left_x.neg", "value": 0.5}""",
            """{"frame": 0, "code": "pad.a", "press": true, "player": 1}""",
        )
        system.update(1f / 60f)

        assertEquals(-0.5f, system.reader.gamepadAxis(0))
        assertEquals(InputScheme.GAMEPAD, system.schemes.active)
        assertEquals(listOf(false, true), listOf(0, 1).map { system.players.reader(it).isGamepadButtonDown(0) })
        assertEquals(2, system.players.connected)

        system.stopTimeline()
        assertEquals(0f, system.reader.gamepadAxis(0))
        assertEquals(0, system.players.connected)
    }

    @Test
    fun InputSystem_ARebindTakesTheRawPressAndHidesItFromTheGame() {
        play(
            """{"frame": 1, "code": "key.space", "press": true}""",
            """{"frame": 3, "code": "key.space", "press": false}""",
            """{"frame": 5, "code": "key.space", "tap": true}""",
        )
        var captured: ActionBinding? = null
        system.bindingListener.listen { captured = it }

        val down = frames(7) { system.reader.isActionDown("jump") }

        assertEquals(ActionBinding.Key(Keys.SPACE), captured)
        assertEquals(listOf(5), down.indices.filter { down[it] })
    }
}
