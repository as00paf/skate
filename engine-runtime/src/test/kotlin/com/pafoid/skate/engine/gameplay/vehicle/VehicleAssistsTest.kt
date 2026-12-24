package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.VehicleDriveComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.VehiclePreset
import com.pafoid.skate.engine.physics3d.VehiclePresets
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

private const val BACKENDS = "com.pafoid.skate.engine.physics3d.PhysicsBackends#joints"

class VehicleAssistsTest {

    @ParameterizedTest
    @MethodSource(BACKENDS)
    fun WithoutTheComponent_TheInputsReachTheWheels(backend: PhysicsBackend) {
        val car = RacingCarRig(backend, config = null)
        car.vehicle.steering = 1f
        car.step(1f / 60f)

        assertNull(car.vehicle.assisted)
        assertEquals(car.vehicle.maxSteerAngle, car.vehicle.wheelStates[0].steerAngle, 1e-3f, "$backend: at once")
    }

    @ParameterizedTest
    @MethodSource(BACKENDS)
    fun Assists_KeepTheDriversInputs_AndStopWhenDisabled(backend: PhysicsBackend) {
        val car = RacingCarRig(backend)
        car.vehicle.steering = 1f
        car.step(1f / 60f)
        assertEquals(1f, car.vehicle.steering, "$backend: the input itself is kept")
        assertTrue(car.vehicle.wheelStates[0].steerAngle < 0.1f, "$backend: the wheel follows at the steering rate")

        assertNotNull(car.vehicle.assisted)
        car.vehicle.gameObject.orFail().getComponent<VehicleDriveComponent>().orFail().enabled = false
        car.step(1f / 60f)
        assertNull(car.vehicle.assisted)
        assertEquals(car.vehicle.maxSteerAngle, car.vehicle.wheelStates[0].steerAngle, 1e-3f, "$backend: raw again")
    }

    @ParameterizedTest
    @MethodSource(BACKENDS)
    fun AirControl_LevelsTheCar_AndTheSteeringTurnsIt(backend: PhysicsBackend) {
        fun jump(control: Float): Pair<Float, Float> {
            val car = RacingCarRig(backend, VehicleDriveConfig(airControl = control))
            car.body.linearVelocity = Vector3f(0f, 9f, 20f)
            car.body.angularVelocity = Vector3f(0.5f, 0f, 0f)
            car.step(0.2f)
            car.vehicle.steering = 1f
            car.step(1.2f)
            return car.upright to car.rotated(0f, 0f, 1f).x
        }
        val (freeUp, freeTurn) = jump(0f)
        val (up, turn) = jump(1f)

        assertTrue(up > freeUp + 0.05f, "$backend: up $up, without help $freeUp")
        assertTrue(up > 0.98f, "$backend: up $up")
        assertTrue(turn < freeTurn - 0.5f, "$backend: steering right turns it right ($turn, without help $freeTurn)")
    }

    @ParameterizedTest
    @MethodSource(BACKENDS)
    fun HandBrake_SlidesTheBackOut_OnlyWithDriftGripUnderOne(backend: PhysicsBackend) {
        fun widestSlide(driftGrip: Float): Float {
            val car = RacingCarRig(backend, VehicleDriveConfig(driftGrip = driftGrip))
            car.rollAt(80f)
            car.vehicle.steering = 1f
            car.vehicle.handBrake = 1f
            var widest = 0f
            car.step(1f) {
                val heading = car.rotated(0f, 0f, 1f)
                widest = maxOf(widest, heading.angle(car.body.linearVelocity))
                false
            }
            return Math.toDegrees(widest.toDouble()).toFloat()
        }

        val drift = widestSlide(0.5f)
        val grip = widestSlide(1f)
        assertTrue(drift > 20f, "$backend: slides $drift degrees")
        assertTrue(grip < 10f, "$backend: without drifting $grip degrees")
    }

    @ParameterizedTest
    @MethodSource(BACKENDS)
    fun Assists_OnAPresetCar_KeepItsPace(backend: PhysicsBackend) {
        fun run(config: VehicleDriveConfig?): Pair<Float, Float> {
            val car = RacingCarRig(backend, config, VehiclePresets.create(VehiclePreset.CAR))
            car.vehicle.throttle = 1f
            val launch = car.step(20f) { car.speed * 3.6f >= 100f }
            car.vehicle.throttle = 0f
            car.vehicle.brake = 1f
            val start = car.position()
            car.step(10f) { car.speed < 0.1f }
            return launch to car.position().distance(start)
        }
        val (rawLaunch, rawBraking) = run(null)
        val (launch, braking) = run(VehicleDriveConfig())

        assertTrue(launch < rawLaunch * 1.05f, "$backend: 0-100 km/h in $launch s, without assists $rawLaunch s")
        assertTrue(braking < rawBraking * 1.05f, "$backend: 100-0 km/h in $braking m, without assists $rawBraking m")
    }

    @Test
    fun VehicleDriveComponent_RoundTrips() {
        val serializer = Serializer()
        val config = VehicleDriveConfig(steerRate = 2f, antiLock = 0.5f).apply { steerSpeedCurve.removeAt(0) }
        val drive = VehicleDriveComponent(config)

        assertEquals(drive, serializer.decode<Component>(serializer.encode<Component>(drive)))
    }
}
