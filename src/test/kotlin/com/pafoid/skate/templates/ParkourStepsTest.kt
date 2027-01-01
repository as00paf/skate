package com.pafoid.skate.templates

import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.abs
import kotlin.math.sqrt

class ParkourStepsTest {
    private class Flight(val name: String, val base: Float, val riser: Float, val steps: Int, val up: Boolean = true) {
        val length = steps * TREAD
        val rise = steps * riser
        val footZ = FIRST - if (up) 0f else length + TOP

        private fun slab(from: Float, to: Float, top: Float) = ParkourTemplate.CourseBox(
            "Tread $from", Vector3f(-4f, -0.5f, to), Vector3f(4f, top, from), ParkourTemplate.COURSE.first().color,
        )

        val boxes = if (up) {
            (0 until steps).map { i ->
                val far = if (i == steps - 1) TOP else TREAD
                slab(FIRST - i * TREAD, FIRST - i * TREAD - far, base + (i + 1) * riser)
            } + (if (base > 0f) listOf(slab(20f, FIRST, base)) else emptyList())
        } else {
            (1..steps).map { i -> slab(FIRST - (steps - i) * TREAD, FIRST - (steps - i + 1) * TREAD, i * riser) } +
                slab(20f, FIRST, rise + riser)
        }

        private fun ramp(ahead: Float) =
            if (up) {
                base + ((ahead + TREAD) / length).coerceIn(0f, 1f) * rise
            } else {
                (rise + riser) * (1f - ahead / (length + TREAD)).coerceIn(0f, 1f)
            }

        fun foot(z: Float): Float = (-60..60).maxOf { i ->
            val aside = i / 60f * RADIUS
            ramp(FIRST - z + aside) - RADIUS + sqrt(RADIUS * RADIUS - aside * aside)
        }
    }

    private fun starts() = (0 until 10).map { it * 0.093f }

    private fun faults(flow: ParkourFlow, flight: Flight, start: Float): List<String> {
        val from = Vector3f(0f, (if (flight.up) flight.base else flight.rise + flight.riser) + 0.05f, start)
        val frames = flow.record(FlowRun(flight.name, flight.boxes, 110, from) { run() })
        val over = frames.zipWithNext().filter { (_, b) -> b.feet.z in FIRST - flight.length - 1.5f..FIRST + 1f }
        val off = over.maxBy { (_, b) -> abs(b.feet.y - flight.foot(b.feet.z)) }.second
        val slow = over.minBy { (a, b) -> a.feet.z - b.feet.z }
        val slowest = (slow.first.feet.z - slow.second.feet.z) * 60f
        val top = FIRST - flight.length + if (flight.up) TREAD else -TREAD
        val late = over.map { it.second }.filter { it.feet.z < top }.take(3).last()
        val airborne = over.count { (_, b) -> !b.grounded }
        val name = "${flight.name} from $start"
        val cm = 100f * (off.feet.y - flight.foot(off.feet.z))
        return listOfNotNull(
            "$name: $cm cm off the slope at ${FIRST - off.feet.z}".takeIf { abs(cm) > 5f },
            "$name: slows to $slowest m/s at ${FIRST - slow.second.feet.z}".takeIf { slowest < 7.5f },
            "$name: in the air at the end".takeIf { !late.grounded },
            "$name: $airborne frames in the air".takeIf { airborne > 0 },
            "$name: makes a move".takeIf { over.any { it.second.move != TraversalState.NONE } },
        )
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun RunningOverSteps_HisFeetFollowTheirSlope(backend: PhysicsBackend) = ParkourCourse(backend).use { course ->
        val flow = ParkourFlow(course)
        val flights = listOf(
            Flight("stairs of 0.15 m", 0f, 0.15f, 5), Flight("stairs of 0.30 m", 0f, 0.3f, 5),
            Flight("line A's steps", 2.2f, 0.5f / 3f, 3),
            Flight("stairs of 0.15 m down", 0f, 0.15f, 5, up = false),
            Flight("stairs of 0.30 m down", 0f, 0.3f, 5, up = false),
        )
        val faults = flights.flatMap { flight -> starts().flatMap { faults(flow, flight, it) } }
        assertEquals("", faults.joinToString("\n"))
    }

    private companion object {
        const val TREAD = 0.3f
        const val FIRST = -7f
        const val TOP = 8f
        const val RADIUS = ParkourTemplate.RUNNER_RADIUS
    }
}
