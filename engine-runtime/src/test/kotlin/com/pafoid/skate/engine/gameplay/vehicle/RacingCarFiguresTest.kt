package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.physics3d.PhysicsBackend
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.math.abs

private const val BACKENDS = "com.pafoid.skate.engine.physics3d.PhysicsBackends#joints"

/** The driving figures of the tuned racing car on dry asphalt, driven as a player on keys does: full inputs. */
class RacingCarFiguresTest {

    @ParameterizedTest
    @MethodSource(BACKENDS)
    fun FullThrottle_ReachesHundred_WithoutSpinningItsWheels(backend: PhysicsBackend) {
        val car = RacingCarRig(backend)
        car.vehicle.throttle = 1f
        var spinning = 0
        val time = car.step(10f) {
            if (car.vehicle.wheelStates.drop(2).any { it.longitudinalSlip > 0.2f }) spinning++
            car.speed * 3.6f >= 100f
        }
        val share = spinning / (time * 60f)

        assertTrue(time in 4.5f..5.5f, "$backend: 0-100 km/h in $time s")
        assertTrue(share < 0.1f, "$backend: a driven wheel slips over 20% in $share of the steps")
    }

    @ParameterizedTest
    @MethodSource(BACKENDS)
    fun FullThrottle_SettlesAtTheTopSpeed(backend: PhysicsBackend) {
        val car = RacingCarRig(backend)
        car.vehicle.throttle = 1f
        car.step(42f)
        val before = car.speed * 3.6f
        car.step(5f)
        val top = car.speed * 3.6f

        assertTrue(top in 200f..220f, "$backend: top speed $top km/h")
        assertEquals(before, top, 2f, "$backend: no longer accelerating")
    }

    @ParameterizedTest
    @MethodSource(BACKENDS)
    fun FullBrake_StopsFromHundred_WithoutALockedWheel(backend: PhysicsBackend) {
        val car = RacingCarRig(backend)
        car.rollAt(101f)
        car.step(5f) { car.speed * 3.6f <= 100f }
        val start = car.position()
        car.vehicle.brake = 1f
        var locked = 0
        car.step(10f) {
            val turning = car.vehicle.wheelStates.map { abs(it.angularVelocity) * car.vehicle.wheels[0].radius }
            if (car.speed > 3f && turning.any { it < 0.1f * car.speed }) locked++
            car.speed < 0.1f
        }
        val distance = car.position().distance(start)

        assertTrue(car.speed < 0.1f, "$backend: stopped")
        assertTrue(distance in 38f..45f, "$backend: 100-0 km/h in $distance m")
        assertEquals(0, locked, "$backend: steps with a locked wheel")
    }

    @ParameterizedTest
    @MethodSource(BACKENDS)
    fun FullSteering_CornersAtOneG_WithTheFrontTyresGripping(backend: PhysicsBackend) {
        for (kmh in listOf(40f, 80f, 120f)) {
            val car = RacingCarRig(backend)
            car.rollAt(kmh)
            car.vehicle.steering = 1f
            var frontSlip = 0f
            var upright = 1f
            var acceleration = 0f
            var step = 0
            car.step(5f) {
                car.vehicle.throttle = if (car.speed * 3.6f < kmh) 1f else 0f
                frontSlip = maxOf(frontSlip, car.vehicle.wheelStates.take(2).maxOf { it.lateralSlip })
                upright = minOf(upright, car.upright)
                if (step++ >= 120) acceleration += abs(car.body.angularVelocity.y) * car.speed / 9.81f / 180f
                false
            }
            val slip = Math.toDegrees(frontSlip.toDouble())

            assertTrue(slip < 8.0, "$backend at $kmh km/h: front slip $slip degrees")
            assertTrue(upright > 0.9f, "$backend at $kmh km/h: up $upright")
            if (kmh == 80f) assertTrue(acceleration in 1f..1.2f, "$backend at $kmh km/h: $acceleration g")
        }
    }
}
