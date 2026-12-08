package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TransmissionMode
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.asin

/**
 * PHY-19c: the default 1000 kg car on every backend. Jolt simulates the vehicle natively and is the reference; Bullet and
 * Simple run the engine's [RaycastVehicleSolver] and must match it within the design's tolerances (PHY-19 §8): ride
 * height ±2 cm, 0→50 km/h and braking from 50 ±10 %, top speed and upshift RPM ±5 %, body roll ±1°.
 *
 * Simple's chassis is a small box: the backend collides a dynamic body as its bounding sphere, so the car's real box
 * would rest on the ground. Simple has no shape inertia either (its inverse inertia is the inverse mass): the springs,
 * whose stiffness follows the chassis's effective mass at the wheel, come out stiffer, so its ride height gets ±3 cm
 * and its body roll is only checked to shrink with anti-roll bars.
 */
class VehicleScenarioTest {

    private class Rig(val backend: PhysicsBackend, configure: VehicleComponent.() -> Unit = {}) {
        val vehicle = VehicleComponent().apply(configure)
        val body = RigidBody3D(1000f)
        val system: PhysicsSystem
        var time = 0f

        init {
            val scene = Scene()
            // 100 m ground tiles: Bullet's ray test against one kilometres-wide box is centimetres off
            for (k in 0 until 7) scene.addChild(GameObject("Ground $k").apply {
                addComponent(Transform().apply { translation.set(0f, -0.5f, -50f + 100f * k) })
                addComponent(RigidBody3D(0f, BodyType.Static))
                addComponent(BoxCollider3D(Vector3f(50f, 0.5f, 50f)))
            })
            scene.addChild(GameObject("Car").apply {
                addComponent(Transform().apply { translation.set(0f, 1.2f, 0f) })
                addComponent(body)
                addComponent(BoxCollider3D(if (backend == PhysicsBackend.SIMPLE) Vector3f(0.2f, 0.1f, 0.2f) else Vector3f(1f, 0.3f, 1.8f)))
                addComponent(vehicle)
            })
            system = PhysicsSystem(mockk(relaxed = true), null, PhysicsBackends.create(backend))
            val manager = SystemManager()
            manager.addSystem(system)
            manager.loadScene(scene)
            manager.start()
            scene.start()
        }

        fun step(n: Int = 1) = repeat(n) {
            system.fixedUpdate(DT)
            time += DT
        }

        val height get() = body.getWorldPosition().y
        val speed get() = body.linearVelocity.z

        /** Roll in degrees: how far the chassis's side axis tilts out of the horizontal. */
        val rollDegrees: Float
            get() {
                val side = Vector3f(1f, 0f, 0f).rotate(body.rawBody!!.getRotation(Quaternionf()))
                return Math.toDegrees(asin(side.y.coerceIn(-1f, 1f).toDouble())).toFloat()
            }

        /** Full throttle until [speed] reaches [target] m/s; false if it takes longer than [limit] seconds. */
        fun accelerateTo(target: Float, limit: Float = 30f): Boolean {
            vehicle.throttle = 1f
            val end = time + limit
            while (speed < target) {
                if (time > end) return false
                step()
            }
            return true
        }

        /** Holds [target] m/s with a proportional throttle for [seconds]. */
        fun cruise(target: Float, seconds: Float, sample: () -> Unit = {}) {
            val end = time + seconds
            while (time < end) {
                vehicle.throttle = ((target - body.linearVelocity.length()) * 0.5f).coerceIn(0f, 1f)
                step()
                sample()
            }
        }
    }

    /** One backend's results, measured once and shared by the tests (Jolt's are the reference for the others). */
    private class Results(backend: PhysicsBackend) {
        val rideHeight: Float by lazy {
            Rig(backend).run {
                step(240)
                assertTrue(vehicle.wheelStates.all { it.grounded }, "$backend: all wheels touch the ground")
                assertEquals(0f, body.linearVelocity.length(), 0.05f, "$backend: the car rests")
                assertEquals(0f, rollDegrees, 0.5f, "$backend: the car rests level")
                val pitch = Vector3f(0f, 0f, 1f).rotate(body.rawBody!!.getRotation(Quaternionf())).y
                assertEquals(0f, Math.toDegrees(asin(pitch.toDouble())).toFloat(), 0.5f, "$backend: the car rests level")
                height
            }
        }

        val zeroTo50: Float by lazy {
            Rig(backend).run {
                step(120)
                val start = time
                assertTrue(accelerateTo(KMH_50), "$backend: reaches 50 km/h")
                time - start
            }
        }

        /** At part throttle: at full throttle the rear wheels spin, and no backend shifts up while they slip. */
        val upshiftRpm: Float by lazy {
            Rig(backend).run {
                step(120)
                vehicle.throttle = 0.2f
                var before = 0f
                while (vehicle.currentGear < 2 && time < 30f) {
                    before = vehicle.engineRpm
                    step()
                }
                assertEquals(2, vehicle.currentGear, "$backend: shifts into second")
                before
            }
        }

        val topSpeedInSecond: Float by lazy {
            Rig(backend, { transmission.mode = TransmissionMode.MANUAL }).run {
                step(120)
                vehicle.shiftUp = true
                step()
                vehicle.shiftUp = true
                step()
                assertEquals(2, vehicle.currentGear, "$backend: manual shifts into second")
                vehicle.throttle = 1f
                var top = 0f
                repeat(12 * 60) {
                    step()
                    top = maxOf(top, speed)
                }
                top
            }
        }

        val brakingDistance: Float by lazy {
            Rig(backend).run {
                step(120)
                assertTrue(accelerateTo(KMH_50), "$backend: reaches 50 km/h")
                vehicle.throttle = 0f
                vehicle.brake = 1f
                val start = body.getWorldPosition().z
                val end = time + 10f
                while (body.linearVelocity.length() > 0.2f && time < end) step()
                assertTrue(time < end, "$backend: stops within 10 s")
                body.getWorldPosition().z - start
            }
        }

        val rollWithBars: Float by lazy { roll(backend, antiRoll = true) }
        val rollWithoutBars: Float by lazy { roll(backend, antiRoll = false) }

        /**
         * Mean roll in a steady 2 m/s² turn (10 m/s, about 48 m radius). The bars are stiffened to 20 kN/m: the
         * default 1 kN/m changes the roll of springs this stiff by too little to measure.
         */
        private fun roll(backend: PhysicsBackend, antiRoll: Boolean): Float = Rig(backend, {
            if (antiRoll) antiRollBars.forEach { it.stiffness = 20000f } else antiRollBars.clear()
        }).run {
            step(120)
            cruise(10f, 3f)
            vehicle.steering = 0.1f
            cruise(10f, 3f)
            var sum = 0f
            var n = 0
            cruise(10f, 1f) {
                sum += rollDegrees
                n++
            }
            abs(sum / n)
        }
    }

    private fun results(backend: PhysicsBackend) = cache.computeIfAbsent(backend) { Results(it) }


    private fun reference() = results(PhysicsBackend.JOLT)

    private fun assertRelative(expected: Float, actual: Float, fraction: Float, what: String) =
        assertEquals(expected, actual, abs(expected) * fraction, "$what: reference $expected, got $actual")

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun rideHeight_MatchesJoltWithinTwoCentimetres_ThreeOnSimple(backend: PhysicsBackend) {
        val tolerance = if (backend == PhysicsBackend.SIMPLE) 0.03f else 0.02f
        assertEquals(reference().rideHeight, results(backend).rideHeight, tolerance, "$backend ride height")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun zeroTo50_MatchesJoltWithinTenPercent(backend: PhysicsBackend) {
        assertRelative(reference().zeroTo50, results(backend).zeroTo50, 0.10f, "$backend 0-50 km/h seconds")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun upshiftRpm_IsTheShiftPointWithinFivePercent(backend: PhysicsBackend) {
        val shiftUpRpm = VehicleComponent().transmission.shiftUpRpm
        assertRelative(shiftUpRpm, results(backend).upshiftRpm, 0.05f, "$backend RPM at the 1-2 shift")
        assertRelative(reference().upshiftRpm, results(backend).upshiftRpm, 0.05f, "$backend RPM at the 1-2 shift")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun topSpeedInSecond_IsTheRedLineSpeedWithinFivePercent(backend: PhysicsBackend) {
        val car = VehicleComponent()
        // Red line through second gear and the differential, at the rolling radius
        val redLine = car.engine.maxRpm / VehicleDrivetrainModel.ANGULAR_VELOCITY_TO_RPM /
            (car.transmission.gearRatios[1] * car.effectiveDifferentials().single().differentialRatio) * car.wheels[0].radius
        assertRelative(redLine, results(backend).topSpeedInSecond, 0.05f, "$backend top speed in 2nd")
        assertRelative(reference().topSpeedInSecond, results(backend).topSpeedInSecond, 0.05f, "$backend top speed in 2nd")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun brakingFrom50_MatchesJoltWithinTenPercent(backend: PhysicsBackend) {
        assertRelative(reference().brakingDistance, results(backend).brakingDistance, 0.10f, "$backend braking metres")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun bodyRoll_ShrinksWithAntiRollBars_AndMatchesJoltWithinOneDegree(backend: PhysicsBackend) {
        val r = results(backend)
        assertTrue(r.rollWithoutBars > 0.3f, "$backend: the body rolls in the turn (${r.rollWithoutBars}°)")
        assertTrue(r.rollWithBars < r.rollWithoutBars, "$backend: anti-roll bars reduce roll (${r.rollWithBars}° vs ${r.rollWithoutBars}°)")
        if (backend == PhysicsBackend.SIMPLE) return
        assertEquals(reference().rollWithBars, r.rollWithBars, 1f, "$backend roll with bars")
        assertEquals(reference().rollWithoutBars, r.rollWithoutBars, 1f, "$backend roll without bars")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun handBrake_LocksTheRearWheelsOnly(backend: PhysicsBackend) {
        Rig(backend).run {
            step(120)
            assertTrue(accelerateTo(8f), "$backend: reaches 8 m/s")
            vehicle.throttle = 0f
            vehicle.handBrake = 1f

            step(30)

            val w = vehicle.wheelStates
            assertTrue(abs(w[2].angularVelocity) < 0.5f && abs(w[3].angularVelocity) < 0.5f,
                "$backend: rear wheels locked (${w[2].angularVelocity}, ${w[3].angularVelocity} rad/s)")
            assertTrue(abs(w[0].angularVelocity) > 5f, "$backend: front wheels still roll (${w[0].angularVelocity} rad/s)")
            assertTrue(w[2].longitudinalSlip > 0.5f, "$backend: the locked rear slides (slip ${w[2].longitudinalSlip})")
        }
    }

    companion object {
        private const val DT = 1f / 60f
        private const val KMH_50 = 50f / 3.6f
        private val cache = ConcurrentHashMap<PhysicsBackend, Results>()
    }
}
