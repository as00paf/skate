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
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.NoInputBackend
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.ProjectContext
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

        // 0.1 s is the start of frame 6 at 1/60 s per frame.
        assertEquals(List(6) { -0.5f } + List(4) { 0f }, steer)
        assertEquals(listOf(3), jumpPresses)
        assertEquals(listOf(3 to ActionPhase.STARTED, 5 to ActionPhase.CANCELED), published)
        assertTrue(system.timeline!!.isFinished)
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
        val take = system.recording.stop()!!.toTimeline()
        assertNull(system.recording.recorder)

        system.playTimeline(InputTimeline.parse(take.toJsonl()))
        assertEquals(recorded, run())
        assertEquals(listOf("steer", "jump"), take.events.map { it.action }.distinct(), "only actions that changed")
    }
}
