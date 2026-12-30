package com.pafoid.skate.templates

import com.pafoid.skate.engine.physics3d.PhysicsBackend
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.cos
import kotlin.math.sin

class RacingBarrierTest {
    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun `a car that hits a barrier at top speed stays on the circuit`(backend: PhysicsBackend) {
        for (heading in listOf(20f, 45f, 90f, -45f)) {
            RacingDrive(backend, Vector3f(0f, RacingTemplate.START_HEIGHT, 250f), heading).use { car ->
                val yaw = Math.toRadians(heading.toDouble()).toFloat()
                car.body.linearVelocity = Vector3f(sin(yaw), 0f, cos(yaw)).mul(TOP_SPEED)
                car.step(240)
                val beside = RacingTrack.distance(car.position.x, car.position.z)
                val barrier = RacingRoad.barrier(250f, if (heading > 0f) RoadSide.LEFT else RoadSide.RIGHT)
                assertTrue(beside < barrier + 1f, "$backend, $heading: at ${car.position}")
            }
        }
    }

    private companion object {
        const val TOP_SPEED = 50f
    }
}
