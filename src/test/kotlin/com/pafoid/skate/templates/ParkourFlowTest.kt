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

    private class Ceiling(
        val run: String,
        val popCm: Float,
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
                over("${most.run}: the head turns by degrees", FlowMetrics.headTurn(frames), most.headDegrees),
                over("${most.run}: the camera jumps by m", FlowMetrics.cameraJump(frames), most.cameraJump),
                over("${most.run}: seconds lost", FlowMetrics.secondsLost(frames, -6f, -14f), most.lost),
            )
        }
        assertEquals(emptyList<String>(), worse)
    }

    private companion object {
        val CEILINGS = listOf(
            Ceiling("jump-run", 41f, 10f, 0.01f, 0.01f),
            Ceiling("vault-run-0", 68f, 131f, 0.11f, 0.05f),
            Ceiling("slide", 91f, 28f, 0.21f, 0.03f),
            Ceiling("ledge-run", 95f, 103f, 0.07f, 1.4f),
            Ceiling("wallrun-0", 30f, 118f, 0.1f, 1.57f),
            Ceiling("ladder-run", 292f, 88f, 0.15f, 2.96f),
            Ceiling("swing", 66f, 25f, 3.64f, 1.07f),
        )
    }
}
