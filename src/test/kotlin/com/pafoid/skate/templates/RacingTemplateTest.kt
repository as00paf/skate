package com.pafoid.skate.templates

import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.abs

class RacingTemplateTest {
    @Test
    fun `race_kts reads the template's laps, cars, gates, buttons and actions`() {
        val script = requireNotNull(RacingTemplate::class.java.getResource(RacingTemplate.SCRIPT_RESOURCE)).readText()
        val actions = RacingTemplate.inputActions.actions.map { it.id }
        val cars = RacingRival.entries.flatMap { listOf(it.car, it.nameKey) }
        val buttons = RacingChoice.RACES.map(RacingChoice::raceButton) + RacingChoice.TRIAL_BUTTON
        val names = actions + cars + buttons + RacingTemplate.CAR + RacingTemplate.RACING_LINE
        assertEquals(emptyList<String>(), names.filterNot { "\"$it\"" in script })
        assertTrue("\"${RacingTemplate.GATE_PREFIX}" in script)
        assertTrue("val LAPS = ${RacingTemplate.LAPS}" in script)
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun `a better driver is faster, and keeps to the road`(backend: PhysicsBackend) {
        val times = listOf(0f, 0.5f, 1f).map { race(backend, it, COMPARED_GATES) }.map { it.last() - it.first() }
        assertTrue(times.zipWithNext().all { (slow, fast) -> fast < slow - 1f }, "$backend: $times")
    }

    private fun race(backend: PhysicsBackend, skill: Float, gates: Int): List<Float> =
        RacingDrive(backend, skill = skill).use { car ->
            val passed = mutableListOf<Float>()
            val surfaces = mutableSetOf<String?>()
            var previous = car.position
            var steps = 0
            var upright = 1f
            while (passed.size <= gates && steps < (gates + 1) * MOST_STEPS_TO_A_GATE) {
                car.step()
                steps++
                surfaces += car.wheelSurfaces
                upright = minOf(upright, car.rotated(0f, 1f, 0f).y)
                val position = car.position
                if (crossed(RacingTemplate.GATES[passed.size % RacingTemplate.GATES.size], previous, position)) {
                    passed += steps * RacingDrive.DT
                }
                previous = position
            }
            car.step()
            val run = "$backend, skill $skill: gates at $passed, up $upright, on $surfaces, car at $previous"
            assertEquals(gates + 1, passed.size, run)
            assertEquals(1 + gates / RacingTemplate.GATES.size, car.driver?.lap, run)
            assertTrue(surfaces.all { it in ROAD_SURFACES }, run)
            assertTrue(upright > 0.95f, run)
            passed
        }

    private fun crossed(gate: RacingTemplate.Gate, from: Vector3f, to: Vector3f): Boolean {
        val (dx, dz) = gate.direction
        val before = (from.x - gate.x) * dx + (from.z - gate.z) * dz
        val after = (to.x - gate.x) * dx + (to.z - gate.z) * dz
        val across = (to.x - gate.x) * dz - (to.z - gate.z) * dx
        return before < 0f && after >= 0f && abs(across) <= RacingTemplate.GATE_HALF_WIDTH
    }

    private companion object {
        const val COMPARED_GATES = 2
        const val MOST_STEPS_TO_A_GATE = 30 * 60
        val ROAD_SURFACES = setOf(SurfaceTypes.ASPHALT.id, SurfaceTypes.CONCRETE.id)
    }
}
