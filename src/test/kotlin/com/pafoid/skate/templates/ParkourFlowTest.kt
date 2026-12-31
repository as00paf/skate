package com.pafoid.skate.templates

import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ParkourFlowTest {
    private val course = ParkourCourse()
    private val flow = ParkourFlow(course)

    @AfterAll
    fun cleanup() = course.close()

    private class Fade(val popCm: Float, val turnDegrees: Float, val endCm: Float)

    private class Ceiling(
        val run: String,
        val popCm: Float,
        val fade: Fade,
        val headDegrees: Float,
        val cameraJump: Float,
        val lost: Float,
    )

    private fun over(what: String, seen: Float, most: Float) = if (seen > most) "$what $seen, at most $most" else null

    @Test
    fun Moves_FlowNoWorseThanMeasured() {
        val worse = CEILINGS.flatMap { most ->
            val frames = flow.record(ParkourFlowCourses.singles.first { it.name == most.run })
            listOfNotNull(
                over("${most.run}: the pose pops by cm", FlowMetrics.pop(frames), most.popCm),
                over("${most.run}: a fade pops by cm", FlowMetrics.fadePop(frames), most.fade.popCm),
                over("${most.run}: a fade turns by degrees", FlowMetrics.fadeTurn(frames), most.fade.turnDegrees),
                over("${most.run}: the end of a fade pops by cm", FlowMetrics.fadeEndPop(frames), most.fade.endCm),
                over("${most.run}: the head turns by degrees", FlowMetrics.headTurn(frames), most.headDegrees),
                over("${most.run}: the camera jumps by m", FlowMetrics.cameraJump(frames), most.cameraJump),
                over("${most.run}: seconds lost", FlowMetrics.secondsLost(frames, -6f, -14f), most.lost),
            )
        }
        assertEquals(emptyList<String>(), worse)
    }

    private companion object {
        val CEILINGS = listOf(
            Ceiling("jump-run", 7f, Fade(7f, 23f, 5f), 14f, 0.01f, 0.01f),
            Ceiling("vault-run-0", 72f, Fade(36f, 78f, 53f), 133f, 0.11f, 0.05f),
            Ceiling("slide", 11f, Fade(11f, 17f, 4f), 6f, 0.21f, 0.03f),
            Ceiling("ledge-run", 37f, Fade(13f, 41f, 15.1f), 93f, 0.07f, 1.4f),
            Ceiling("wallrun-0", 13f, Fade(9f, 27f, 8f), 121f, 0.1f, 1.57f),
            Ceiling("ladder-run", 39f, Fade(22f, 23f, 15.1f), 88f, 0.15f, 2.96f),
            Ceiling("swing", 42f, Fade(40f, 16f, 7f), 24f, 3.64f, 1.07f),
            Ceiling("bars", 34f, Fade(28f, 11f, 6f), 25f, 0.05f, 1.33f),
        )
    }
}
