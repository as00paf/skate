package com.pafoid.skate.templates

import com.pafoid.skate.engine.physics3d.PhysicsBackend
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class RacingStartTest {
    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun `full throttle covers the same distance whichever step it starts on`(backend: PhysicsBackend) {
        val distances = (0 until START_STEPS).map { distanceAfter(backend, it) }
        assertTrue(distances.max() <= distances.min() * MAX_SPREAD, "$backend: $distances")
        assertTrue(distances.min() > MIN_DISTANCE, "$backend: $distances")
    }

    private fun distanceAfter(backend: PhysicsBackend, waitSteps: Int): Float = RacingDrive(backend).use { car ->
        car.step(waitSteps)
        val from = car.position
        car.vehicle.throttle = 1f
        car.step(DRIVE_STEPS)
        car.position.distance(from)
    }

    private companion object {
        const val START_STEPS = 25
        const val DRIVE_STEPS = 180
        const val MAX_SPREAD = 1.03f
        const val MIN_DISTANCE = 26f
    }
}
