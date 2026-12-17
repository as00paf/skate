package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.input.NoInputBackend
import com.pafoid.skate.engine.input.TimelineAt
import com.pafoid.skate.engine.input.TimelineEvent
import com.pafoid.skate.engine.input.TimelineInput
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.time.LocalDateTime

class PlayInputRecorderTest {
    private val time = LocalDateTime.of(2026, 12, 16, 21, 30, 5)

    private class World {
        val systems = SystemManager()
        val input = InputSystem(InputProvider(LoggerService(), NoInputBackend), EventSystem())
        val action: String
        var playing = false

        init {
            systems.addSystem(input)
            systems.loadScene(Scene("Main"))
            systems.start()
            action = input.actionMap.names.first()
        }

        fun step(dt: Float, frames: Int = 1) = repeat(frames) { systems.update(dt) }

        /** Holds [action] down (or lets it go) from the next frame on. */
        fun press(down: Boolean) {
            val event = TimelineEvent(TimelineAt.Frame(0), action, TimelineInput.Press(down))
            input.playTimeline(InputTimeline(listOf(event)))
        }
    }

    @Test
    fun PlayInputRecorder_RecordsOnlyRunningFrames_AndWritesASecondsTakeUnderCapturesInput(@TempDir dir: File) {
        val world = World()
        val recorder = PlayInputRecorder({ world.systems }, { world.playing }, { time })
        assertTrue(recorder.start("Main Level"))
        assertTrue(recorder.isRecording)

        // Held from the start: edit-mode frames before Play are not part of the take.
        world.press(true)
        world.step(0.1f, frames = 3)
        assertEquals(0, recorder.recorder!!.frame, "nothing recorded in edit mode")

        world.playing = true
        world.step(0.1f, frames = 5)
        // Paused: the input system still runs, the take's clock does not.
        world.systems.paused = true
        world.step(0.1f, frames = 4)
        world.systems.paused = false
        world.press(false)
        world.step(0.1f, frames = 2)
        assertEquals(7, recorder.recorder!!.frame, "5 frames before the pause and 2 after")

        val file = recorder.stop(dir)
        assertNotNull(file)
        assertFalse(recorder.isRecording)
        assertEquals(File(dir, "Captures/input/Main_Level-20261216-213005.jsonl"), file)
        val take = InputTimeline.parse(file!!.readText())
        assertEquals(
            listOf(
                TimelineEvent(TimelineAt.Seconds(0f), world.action, TimelineInput.Press(true)),
                TimelineEvent(TimelineAt.Seconds(0.5f), world.action, TimelineInput.Press(false)),
            ),
            take.events,
        )
        val left = world.systems.systems.none { it.displayName == "Play input recorder" }
        assertTrue(left, "the recording system leaves with the take")
    }

    @Test
    fun PlayInputRecorder_ATakeThatNeverRanSavesNothing(@TempDir dir: File) {
        val world = World()
        val recorder = PlayInputRecorder({ world.systems }, { world.playing }, { time })
        recorder.start("Main")
        world.step(0.1f, frames = 2)
        assertNull(recorder.stop(dir))
        assertFalse(File(dir, PlayInputRecorder.DIR).exists())
        assertNull(recorder.stop(dir), "stopping twice is harmless")
    }

    @Test
    fun PlayInputRecorder_WithoutAnInputSystemDoesNotStart() {
        val recorder = PlayInputRecorder({ SystemManager() }, { true })
        assertFalse(recorder.start("Main"))
        assertFalse(recorder.isRecording)
    }

    @Test
    fun PlayInputRecorder_TakeFileGetsASuffixWhenTheNameIsTaken(@TempDir dir: File) {
        val first = PlayInputRecorder.takeFile(dir, "Main", time)
        first.parentFile.mkdirs()
        first.writeText("")
        val second = PlayInputRecorder.takeFile(dir, "Main", time)
        assertEquals(File(dir, "Captures/input/Main-20261216-213005-2.jsonl"), second)
        assertEquals("scene-20261216-213005.jsonl", PlayInputRecorder.takeFile(dir, "", time).name)
    }
}
