package com.pafoid.skate.templates

import com.pafoid.skate.engine.physics3d.PhysicsBackend
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class RacingSurfaceGripTest {

    private fun speedAfterCoasting(backend: PhysicsBackend, x: Float, surface: String, surfaceGrip: Boolean): Float =
        RacingDrive(backend, Vector3f(x, RacingTemplate.START_HEIGHT, -40f)).use { drive ->
            drive.vehicle.surfaceGrip = surfaceGrip
            drive.body.linearVelocity = Vector3f(0f, 0f, 15f)
            drive.step(180)
            assertEquals(setOf<String?>(surface), drive.wheelSurfaces, "$backend at x $x")
            drive.body.linearVelocity.z
        }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun `the dirt verge slows a car with surface grip, and only that car`(backend: PhysicsBackend) {
        val road = RacingTemplate.CENTER_HALF_X
        val verge = RacingTemplate.TRACK_EDGE_X + RacingTemplate.RUNOFF_X / 2f

        fun lostToTheVerge(surfaceGrip: Boolean) = speedAfterCoasting(backend, road, "asphalt", surfaceGrip) -
            speedAfterCoasting(backend, verge, "dirt", surfaceGrip)
        val plain = lostToTheVerge(surfaceGrip = false)
        val grip = lostToTheVerge(surfaceGrip = true)

        assertEquals(0f, plain, 0.2f, "$backend: without surface grip")
        assertTrue(grip > 3f, "$backend: the verge costs $grip m/s")
    }
}
