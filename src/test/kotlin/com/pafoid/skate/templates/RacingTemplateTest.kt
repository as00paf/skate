package com.pafoid.skate.templates

import com.pafoid.skate.engine.physics3d.PhysicsBackend
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class RacingTemplateTest {
    @Test
    fun `race_kts reads the template's laps, car, gates and actions`() {
        val script = requireNotNull(RacingTemplate::class.java.getResource(RacingTemplate.SCRIPT_RESOURCE)).readText()
        val actions = RacingTemplate.inputActions.actions.map { it.id }
        val names = actions + RacingTemplate.CAR
        assertEquals(emptyList<String>(), names.filterNot { "\"$it\"" in script })
        assertTrue("\"${RacingTemplate.GATE_PREFIX}" in script)
        assertTrue("val LAPS = ${RacingTemplate.LAPS}" in script)
    }

    @Test
    fun `the car races three laps through the gates at racing pace on Bullet`() = race(PhysicsBackend.BULLET)

    @Test
    fun `the car races three laps through the gates at racing pace on Jolt`() = race(PhysicsBackend.JOLT)

    private fun race(backend: PhysicsBackend) = RacingDrive(backend).use { car ->
        val autopilot = RacingAutopilot(car)
        val passed = mutableListOf<Int>()
        val lapSteps = mutableListOf<Int>()
        val surfaces = mutableSetOf<String?>()
        var previous = car.position
        var steps = 0
        var topSpeed = 0f
        var airborne = 0
        var upright = 1f
        while (lapSteps.size <= RacingTemplate.LAPS && steps < 200 * 60) {
            autopilot.drive()
            car.step()
            steps++
            surfaces += car.wheelSurfaces
            topSpeed = maxOf(topSpeed, car.speed * 3.6f)
            if (car.wheelSurfaces.isEmpty()) airborne++
            upright = minOf(upright, car.rotated(0f, 1f, 0f).y)
            val gate = passed.size % RacingTemplate.GATES.size
            val through = crossed(RacingTemplate.GATES[gate], previous, car.position)
            if (through) passed += gate
            if (through && gate == 0) lapSteps += steps
            previous = car.position
        }
        val laps = lapSteps.zipWithNext { from, to -> (to - from) / 60f }
        val run = "$backend: laps $laps, $topSpeed km/h, up $upright, $airborne steps in the air, on $surfaces, " +
            "gates $passed, car at ${car.position}"
        assertEquals(RacingTemplate.LAPS, laps.size, run)
        assertTrue(laps.all { it in 40f..60f }, run)
        assertTrue(topSpeed > RACING_SPEED, run)
        assertTrue(upright > 0.95f, run)
        assertTrue(airborne > 0, run)
    }

    private fun crossed(gate: RacingTemplate.Gate, from: Vector3f, to: Vector3f): Boolean {
        val (dx, dz) = gate.direction
        val before = (from.x - gate.x) * dx + (from.z - gate.z) * dz
        val after = (to.x - gate.x) * dx + (to.z - gate.z) * dz
        val across = (to.x - gate.x) * dz - (to.z - gate.z) * dx
        return before < 0f && after >= 0f && abs(across) <= RacingTemplate.GATE_HALF_WIDTH
    }

    private companion object {
        const val RACING_SPEED = 150f
    }
}
