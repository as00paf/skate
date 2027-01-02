package com.pafoid.skate.templates

import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.tan

class ParkourSlopedTopTest {
    private fun over(what: String, seen: Float, most: Float) = if (seen > most) "$what $seen, at most $most" else null

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun SlopedTops_AreClimbedOntoWithoutAStop(backend: PhysicsBackend) = ParkourCourse(backend).use { course ->
        val worse = ParkourFlowCourses.slopedTops.flatMap { run ->
            val frames = ParkourFlow(course).record(run)
            val first = frames.indexOfFirst { it.move == TraversalState.CLIMB_UP }
            assertTrue(first > 0, "${run.name}: plays ${frames.map { it.move }.distinct()}")
            val end = first + frames.drop(first).takeWhile { it.move == TraversalState.CLIMB_UP }.size
            val around = frames.subList(first - LEAD_IN, end + AFTER)
            val at = frames.last().feet
            val rise = tan(Math.toRadians(run.tilts.getValue("Top").degrees.toDouble())).toFloat()
            val top = EDGE + (FACE - at.z) * rise
            listOfNotNull(
                "${run.name}: ends at $at, the top is at $top"
                    .takeIf { at.z > FACE || at.y !in top - 0.03f..top + 0.05f },
                over("${run.name}: creeps by m", at.distance(frames[frames.size - STOOD].feet), 0.005f),
                over("${run.name}: the pose pops by cm", FlowMetrics.pop(around), SHIPPED_CLIMB_POP),
                over("${run.name}: a fade turns by degrees", FlowMetrics.fadeTurn(around), 20f),
                over("${run.name}: the body's step changes by cm", FlowMetrics.jolt(around), 10f),
                over("${run.name}: the camera moves by m", FlowMetrics.cameraStep(around), 0.3f),
            )
        }
        assertEquals(emptyList<String>(), worse)
    }

    private companion object {
        const val SHIPPED_CLIMB_POP = 36f
        const val LEAD_IN = 50
        const val AFTER = 30
        const val STOOD = 60
        const val EDGE = 2f
        const val FACE = -5f
    }
}
