package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.RigidBody3D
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

    private fun presetCar(backend: PhysicsBackend, config: VehicleDriveConfig?): RacingCarRig {
        val spec = VehiclePresets.spec(VehiclePreset.CAR)
        val half = spec.chassisHalfExtents
        val low = VehiclePresets.centerOfMass(VehiclePreset.CAR, Vector3f(half).negate(), half)
        return RacingCarRig(backend, config, VehiclePresets.create(VehiclePreset.CAR), spec.mass, low.y)
    }

    private fun RacingCarRig.setGroundFriction(friction: Float) = scene.children
        .filter { it.name.startsWith("Ground") }
        .forEach { it.getComponent<RigidBody3D>().orFail().friction = friction }

    @ParameterizedTest
    @MethodSource(BACKENDS)
    fun Assists_OnAPresetCar_LaunchWithLittleWheelspin(backend: PhysicsBackend) {
        fun spinningShare(config: VehicleDriveConfig?, friction: Float): Float {
            val car = presetCar(backend, config)
            car.setGroundFriction(friction)
            car.vehicle.throttle = 1f
            var spinning = 0
            val time = car.step(20f) {
                if (car.vehicle.wheelStates.drop(2).any { it.longitudinalSlip > 0.2f }) spinning++
                car.speed * 3.6f >= 100f
            }
            return spinning / (time * 60f)
        }

        val dry = spinningShare(VehicleDriveConfig(), friction = 1f)
        assertTrue(dry < 0.1f, "$backend: over 20% slip in $dry of the launch")
        val slippery = spinningShare(VehicleDriveConfig(), friction = 0.5f)
        val raw = spinningShare(null, friction = 0.5f)
        assertTrue(slippery < 0.5f * raw, "$backend: slippery ground, $slippery with traction control, $raw without")
    }

    @ParameterizedTest
    @MethodSource(BACKENDS)
    fun Assists_OnAPresetCar_KeepItsPace(backend: PhysicsBackend) {
        fun launch(config: VehicleDriveConfig?): Float {
            val car = presetCar(backend, config)
            car.vehicle.throttle = 1f
            return car.step(20f) { car.speed * 3.6f >= 100f }
        }
        val raw = launch(null)
        val assisted = launch(VehicleDriveConfig())

        assertTrue(assisted < raw * 1.05f, "$backend: 0-100 km/h in $assisted s, without assists $raw s")
    }

    /** Metres in 3 s of full throttle, begun [frame] steps after the car settled and with its own nudge. */
    private fun startDistance(
        backend: PhysicsBackend,
        config: VehicleDriveConfig?,
        friction: Float,
        frame: Int,
    ): Float {
        val car = presetCar(backend, config)
        car.setGroundFriction(friction)
        car.step(frame / 60f)
        car.body.linearVelocity = Vector3f(0.0002f * frame, 0f, 0.0001f * frame)
        val from = car.position()
        car.vehicle.throttle = 1f
        car.step(3f)
        return car.position().distance(from)
    }

    @ParameterizedTest
    @MethodSource(BACKENDS)
    fun PresetCar_StartsEquallyFast_WhicheverFrameItStartsOn(backend: PhysicsBackend) {
        for (friction in listOf(1f, 0.5f)) for (config in listOf(VehicleDriveConfig(), null)) {
            val distances = (0 until 25).map { startDistance(backend, config, friction, it) }

            val case = "$backend, friction $friction, assists ${config != null}"
            assertTrue(distances.max() <= distances.min() * 1.03f, "$case: $distances")
        }
    }

    private class Stop(val distance: Float, val lockedSteps: Int, val turned: Float, val slide: Float)

    /** Full brake from 100 km/h; [brakeScale] makes the brakes stronger. */
    private fun stop(car: RacingCarRig, steering: Float = 0f, brakeScale: Float = 1f): Stop {
        car.vehicle.wheels.forEach { it.maxBrakeTorque *= brakeScale }
        car.rollAt(100f)
        val before = car.body.linearVelocity
        car.vehicle.brake = 1f
        car.vehicle.steering = steering
        var distance = 0f
        var locked = 0
        var turned = 0f
        var slide = 0f
        car.step(10f) {
            val velocity = car.body.linearVelocity
            distance += car.speed / 60f
            if (car.speed > 3f) {
                if (car.vehicle.wheelStates.any { it.longitudinalSlip > 0.9f }) locked++
                turned = Math.toDegrees(before.angle(velocity).toDouble()).toFloat()
                slide = maxOf(slide, Math.toDegrees(car.rotated(0f, 0f, 1f).angle(velocity).toDouble()).toFloat())
            }
            car.speed < 0.1f
        }
        return Stop(distance, locked, turned, slide)
    }

    @ParameterizedTest
    @MethodSource(BACKENDS)
    fun AntiLock_StopsNoLaterThanLockedWheels(backend: PhysicsBackend) {
        val cars = mapOf<String, (VehicleDriveConfig?) -> RacingCarRig>(
            "preset" to { presetCar(backend, it) },
            "racing" to { RacingCarRig(backend, it) },
        )
        for ((name, car) in cars) {
            val case = "$backend $name"
            val eased = stop(car(VehicleDriveConfig()))
            val unassisted = stop(car(null))
            val locked = stop(car(null), brakeScale = 4f)

            assertEquals(0, eased.lockedSteps, "$case: steps with a locked wheel")
            assertTrue(locked.lockedSteps > 100 && unassisted.lockedSteps > 0, "$case: the brakes can lock the wheels")
            assertTrue(eased.distance <= locked.distance, "$case: ${eased.distance} m, locked ${locked.distance} m")
            assertTrue(eased.distance <= unassisted.distance, "$case: without assists ${unassisted.distance} m")
        }
    }

    @ParameterizedTest
    @MethodSource(BACKENDS)
    fun AntiLock_KeepsTheCarSteerable(backend: PhysicsBackend) {
        for (car in listOf(presetCar(backend, VehicleDriveConfig()), RacingCarRig(backend))) {
            val stop = stop(car, steering = 1f)

            assertEquals(0, stop.lockedSteps, "$backend: steps with a locked wheel")
            assertTrue(stop.turned > 45f, "$backend: turned ${stop.turned} degrees")
            assertTrue(stop.slide < 20f, "$backend: slides ${stop.slide} degrees")
        }
    }

    @Test
    fun VehicleDriveComponent_RoundTrips() {
        val serializer = Serializer()
        val config = VehicleDriveConfig(steerRate = 2f, antiLock = 0.5f).apply { steerSpeedCurve.removeAt(0) }
        val drive = VehicleDriveComponent(config)

        assertEquals(drive, serializer.decode<Component>(serializer.encode<Component>(drive)))
    }
}
