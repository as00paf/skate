package com.pafoid.skate.templates

import com.pafoid.skate.engine.physics3d.PhysicsBackend
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class RacingCameraResetTest {

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun `a teleport that turns the car puts the camera behind it at once`(backend: PhysicsBackend) {
        for (turn in listOf(60f, -60f, 180f)) {
            RacingDrive(backend, STRAIGHT).use { car ->
                car.vehicle.throttle = 1f
                car.step(120)

                car.teleport(Vector3f(RacingTemplate.START), car.heading + turn)
                car.step()

                assertTrue(car.cameraOffBehind < 1f, "$backend, $turn: ${car.cameraOffBehind} degrees off")
            }
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun `the camera comes back behind the car after a spin that outran it`(backend: PhysicsBackend) =
        RacingDrive(backend, STRAIGHT).use { car ->
            car.vehicle.throttle = 1f
            car.step(120)
            car.vehicle.handBrake = 1f
            var most = 0f
            repeat(20) {
                car.body.angularVelocity = Vector3f(0f, KNOCK_RAD_PER_S, 0f)
                car.step()
                most = maxOf(most, car.cameraOffBehind)
            }
            car.vehicle.handBrake = 0f
            car.step(180)

            assertTrue(most > 40f, "$backend: only $most degrees off in the spin")
            assertTrue(car.cameraOffBehind < 10f, "$backend: ${car.cameraOffBehind} degrees off at ${car.speed} m/s")
        }

    private companion object {
        val STRAIGHT = Vector3f(RacingTemplate.CENTER_HALF_X, RacingTemplate.START_HEIGHT, -40f)

        const val KNOCK_RAD_PER_S = 4f
    }
}
