package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ScenePlayerTest {
    private class FakeWorld(override val input: InputSystem? = null, val failAt: Int = -1) : PlayWorld {
        val calls = ArrayList<String>()
        private var steps = 0
        override fun start() { calls += "start" }
        override fun step(dt: Float) {
            steps++
            if (steps == failAt) throw IllegalStateException("boom")
            calls += "step $dt"
        }
        override fun stop() { calls += "stop" }
    }

    @Test
    fun Play_ShowsFrameZeroBeforeStart_ThenEachFrameAfterItsStep() {
        val world = FakeWorld()
        val run = ScenePlayer(0.5f).play(world, 2) { world.calls += "frame $it" }
        assertEquals(listOf("frame 0", "start", "step 0.5", "frame 1", "step 0.5", "frame 2", "stop"), world.calls)
        assertEquals(2, run.frames)
        assertEquals(emptyList<String>(), run.unknownActions)
    }

    @Test
    fun Play_ZeroFrames_OnlyShowsTheLoadedState() {
        val world = FakeWorld()
        ScenePlayer(0.1f).play(world, 0) { world.calls += "frame $it" }
        assertEquals(listOf("frame 0", "start", "stop"), world.calls)
    }

    @Test
    fun Play_StopsTheWorld_WhenAStepThrows() {
        val world = FakeWorld(failAt = 2)
        assertThrows(IllegalStateException::class.java) { ScenePlayer(0.1f).play(world, 5) }
        assertEquals("stop", world.calls.last())
    }

    @Test
    fun Play_StartsTheTimelineAfterFrameZero_AndReturnsUnknownActions() {
        val input = mockk<InputSystem>(relaxed = true)
        val timeline = InputTimeline.parse("""{"frame": 0, "action": "Nope", "tap": true}""")
        val order = ArrayList<String>()
        every { input.playTimeline(timeline) } answers { order += "timeline"; listOf("Nope") }
        val world = FakeWorld(input)
        val run = ScenePlayer(0.1f, timeline).play(world, 1) { order += "frame $it" }
        assertEquals(listOf("frame 0", "timeline", "frame 1"), order)
        assertEquals(listOf("Nope"), run.unknownActions)
        verify(exactly = 1) { input.playTimeline(timeline) }
    }

    @Test
    fun Play_ATimelineWithNoInputSystem_Fails() {
        val world = FakeWorld(input = null)
        val e = assertThrows(OpFailure::class.java) { ScenePlayer(0.1f, InputTimeline(emptyList())).play(world, 1) }
        assertTrue(e.message.orFail().contains("input system"), e.message)
        assertEquals("stop", world.calls.last())
    }

    @Test
    fun InputTimelines_ReadInlineJson_AFile_OrAProjectRelativeFile(@TempDir dir: File) {
        assertEquals(1, InputTimelines.load("""[{"frame": 3, "action": "Jump", "press": true}]""", null).events.size)
        assertEquals(1, InputTimelines.load("""{"frame": 3, "action": "Jump", "press": true}""", null).events.size)
        val file = File(dir, "moves.jsonl").apply { writeText("{\"frame\": 0, \"action\": \"Jump\", \"tap\": true}\n\n{\"frame\": 4, \"action\": \"Steer\", \"value\": -0.5}\n") }
        assertEquals(2, InputTimelines.load(file.absolutePath, null).events.size)
        assertEquals(2, InputTimelines.load("moves.jsonl", dir).events.size, "relative to the project")
    }

    @Test
    fun InputTimelines_ReportBadTimelines_AsOperationFailures(@TempDir dir: File) {
        val missing = assertThrows(OpFailure::class.java) { InputTimelines.load("nowhere.jsonl", dir) }
        assertTrue(missing.message.orFail().contains("not found"), missing.message)
        val bad = assertThrows(OpFailure::class.java) { InputTimelines.load("""[{"frame": 0, "action": "Jump", "jump": true}]""", dir) }
        assertTrue(bad.message.orFail().startsWith("Input timeline: event 1: unknown key 'jump'"), bad.message)
    }
}
