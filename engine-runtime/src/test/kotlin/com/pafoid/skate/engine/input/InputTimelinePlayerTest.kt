package com.pafoid.skate.engine.input

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class InputTimelinePlayerTest {
    private val dt = 1f / 60f
    private val scripted = ScriptedActions()

    private fun player(text: String) = InputTimelinePlayer(InputTimeline.parse(text), scripted)

    /** The value of [action] seen on each of [frames] frames. */
    private fun InputTimelinePlayer.trace(action: String, frames: Int): List<Float> =
        List(frames) { step(dt); scripted.value(action) }

    @Test
    fun Player_FrameKeysFireOnTheirFrameAndValuesHold() {
        val p = player(
            """
            {"frame": 0, "action": "Steer", "value": -0.5}
            {"frame": 2, "action": "Steer", "value": 0}
            """.trimIndent()
        )
        assertEquals(listOf(-0.5f, -0.5f, 0f, 0f), p.trace("Steer", 4))
        assertTrue(p.isFinished)
        assertEquals(4, p.frame)
    }

    @Test
    fun Player_PressHoldsUntilReleased() {
        val p = player(
            """
            {"frame": 1, "action": "Jump", "press": true}
            {"frame": 3, "action": "Jump", "press": false}
            """.trimIndent()
        )
        assertEquals(listOf(0f, 1f, 1f, 0f), p.trace("Jump", 4))
    }

    @Test
    fun Player_TapIsDownForExactlyOneFrame() {
        val p = player("""{"frame": 1, "action": "Jump", "tap": true}""")
        assertEquals(listOf(0f, 1f, 0f, 0f), p.trace("Jump", 4))
    }

    @Test
    fun Player_SecondsFireOnTheFirstFrameStartingAtOrAfterThem() {
        // 60 steps of 1/60 sum to just under 1.0 in floats; the event still fires on frame 60.
        val p = player(
            """
            {"t": 1.0, "action": "Pause", "tap": true}
            {"t": 0.01, "action": "Go", "press": true}
            """.trimIndent()
        )
        val pause = ArrayList<Int>()
        val go = ArrayList<Int>()
        repeat(70) { f ->
            p.step(dt)
            if (scripted.value("Pause") != 0f) pause.add(f)
            if (scripted.value("Go") != 0f && go.isEmpty()) go.add(f)
        }
        assertEquals(listOf(60), pause)
        assertEquals(listOf(1), go, "0.01 s is reached at the start of frame 1 (1/60 s)")
    }

    @Test
    fun Player_SameFrameEventsApplyInFileOrder() {
        val p = player(
            """
            {"frame": 0, "action": "A", "press": true}
            {"frame": 0, "action": "A", "value": 0.25}
            """.trimIndent()
        )
        p.step(dt)
        assertEquals(0.25f, scripted.value("A"))
    }

    @Test
    fun Player_EventsAreNotTimeSortedInTheFile() {
        val p = player(
            """
            {"frame": 2, "action": "A", "press": true}
            {"frame": 0, "action": "B", "press": true}
            """.trimIndent()
        )
        p.step(dt)
        assertEquals(1f, scripted.value("B"))
        assertEquals(0f, scripted.value("A"))
        assertFalse(p.isFinished)
        p.step(dt); p.step(dt)
        assertEquals(1f, scripted.value("A"))
        assertTrue(p.isFinished)
    }

    @Test
    fun ScriptedActions_SetOverridesATapAndClearLetsGo() {
        scripted.tap("A")
        scripted.set("A", 0.5f)
        scripted.endFrame()
        assertEquals(0.5f, scripted.value("A"), "a value set after the tap is held, not released with it")
        scripted.set("B", 1f)
        scripted.clear()
        assertEquals(emptyMap<String, Float>(), scripted.held)
    }
}
