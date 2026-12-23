package com.pafoid.skate.templates

import com.pafoid.skate.engine.physics3d.PhysicsBackend
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RacingEngineSoundTest {

    @Test
    fun `the car idles on the start line, revs up the straight and coasts, on Bullet`() = drive(PhysicsBackend.BULLET)

    @Test
    fun `the car idles on the start line, revs up the straight and coasts, on Jolt`() = drive(PhysicsBackend.JOLT)

    private fun drive(backend: PhysicsBackend) = RacingDrive(backend).use { car ->
        assertEquals(listOf("engine_coast"), car.engineHeard(), "$backend: idle")
        car.vehicle.throttle = 1f
        val heard = mutableSetOf<String>()
        var squeal = 0
        var frames = 0
        while (car.position.z < END_OF_STRAIGHT && frames < MAX_FRAMES) {
            car.step()
            frames++
            val engine = car.engineHeard()
            assertTrue(engine.size in 1..3, "$backend: $engine")
            heard += engine
            if (car.surfacesHeard("skid").isNotEmpty()) squeal++
        }
        assertTrue(squeal < 0.6f * frames, "$backend: squeal in $squeal of $frames frames")
        assertTrue(heard.containsAll(listOf("engine_load_low", "engine_load_high", "engine_shift")), "$backend: $heard")
        car.vehicle.throttle = 0f
        car.step(30)
        assertEquals(listOf("engine_coast"), car.engineHeard() - "engine_shift", "$backend: coasting")
    }

    private companion object {
        const val END_OF_STRAIGHT = 48f
        const val MAX_FRAMES = 900
    }
}
