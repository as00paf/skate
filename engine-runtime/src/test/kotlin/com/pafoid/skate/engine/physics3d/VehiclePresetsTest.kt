package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.WheelConfig
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

class VehiclePresetsTest {

    /** A preset's vehicle on its own default chassis and mass, on a flat ground of [groundFriction]. */
    private class Rig(backend: PhysicsBackend, preset: VehiclePreset, groundFriction: Float) {
        val spec = VehiclePresets.spec(preset)
        val vehicle = VehiclePresets.create(preset)
        val body = RigidBody3D(spec.mass)
        val system: PhysicsSystem

        init {
            val scene = Scene()
            scene.addChild(GameObject("Ground").apply {
                addComponent(Transform().apply { translation.set(0f, -0.5f, 0f) })
                addComponent(RigidBody3D(0f, BodyType.Static).apply { friction = groundFriction })
                addComponent(BoxCollider3D(Vector3f(200f, 0.5f, 200f)))
            })
            scene.addChild(GameObject("Vehicle").apply {
                addComponent(Transform().apply { translation.set(0f, 1f, 0f) })
                addComponent(body)
                addComponent(BoxCollider3D(Vector3f(spec.chassisHalfExtents)))
                addComponent(vehicle)
            })
            system = PhysicsSystem(mockk(relaxed = true), null, PhysicsBackends.create(backend))
            val manager = SystemManager()
            manager.addSystem(system)
            manager.loadScene(scene)
            manager.start()
            scene.start()
        }

        fun step(seconds: Float) = repeat((seconds * 60f).toInt()) { system.fixedUpdate(1f / 60f) }
        val velocity: Vector3f get() = body.linearVelocity
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun car_OnItsChassis_DrivesForwardOnThrottle(backend: PhysicsBackend) = assertDrives(backend, VehiclePreset.CAR)

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun kart_OnItsChassis_DrivesForwardOnThrottle(backend: PhysicsBackend) = assertDrives(backend, VehiclePreset.KART)

    private fun assertDrives(backend: PhysicsBackend, preset: VehiclePreset) {
        val rig = Rig(backend, preset, groundFriction = 0.8f)
        rig.step(2f)
        assertTrue(rig.vehicle.wheelStates.all { it.grounded }, "$backend $preset: settles on its wheels")
        rig.vehicle.throttle = 1f

        rig.step(2f)

        assertTrue(rig.velocity.z > 3f, "$backend $preset: forward speed ${rig.velocity.z}")
        assertEquals(0f, rig.velocity.x, 0.5f, "$backend $preset: drives straight")
        assertTrue(rig.vehicle.wheelStates.all { it.grounded }, "$backend $preset: stays on its wheels")
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun sled_OnItsChassis_GlidesOnSnow_AndIgnoresThrottle(backend: PhysicsBackend) {
        val rig = Rig(backend, VehiclePreset.SLED, groundFriction = 0.05f)
        rig.step(1f)
        rig.vehicle.throttle = 1f
        rig.step(0.5f)
        assertEquals(0f, rig.velocity.length(), 0.1f, "$backend: runners are not driven")
        rig.body.linearVelocity = Vector3f(0f, 0f, 5f)

        rig.step(1f)

        // Coulomb friction 0.05 takes about 0.5 m/s off per second
        assertTrue(rig.velocity.z > 3.5f, "$backend: glide speed ${rig.velocity.z}")
        assertTrue(rig.vehicle.wheelStates.all { it.grounded && it.angularVelocity == 0f }, "$backend: runners slide")
    }

    @Test
    fun create_Car_MatchesTheDefaultVehicleLayout() {
        val car = VehiclePresets.create(VehiclePreset.CAR)

        val default = VehicleComponent()
        assertEquals(default.wheels.size, car.wheels.size)
        assertOffset(Vector3f(-0.8f, -0.3f, 1.17f), car.wheels[0])
        assertOffset(Vector3f(0.8f, -0.3f, 1.17f), car.wheels[1])
        assertOffset(Vector3f(-0.8f, -0.3f, -1.17f), car.wheels[2])
        assertOffset(Vector3f(0.8f, -0.3f, -1.17f), car.wheels[3])
        assertEquals(listOf(true, true, false, false), car.wheels.map { it.steerable })
        assertEquals(listOf(false, false, true, true), car.wheels.map { it.driven })
        assertEquals(listOf(0f, 0f, 4000f, 4000f), car.wheels.map { it.maxHandBrakeTorque })
        assertEquals(2, car.antiRollBars.size)
        assertEquals(listOf(2 to 3), car.differentials.map { it.leftWheel to it.rightWheel })
    }

    @Test
    fun create_Sled_IsFourUndrivenRunners_WithoutDrivetrain() {
        val sled = VehiclePresets.create(VehiclePreset.SLED)

        assertEquals(4, sled.wheels.size)
        assertTrue(sled.wheels.all { it.runner && !it.driven })
        assertTrue(sled.differentials.isEmpty())
        assertTrue(sled.effectiveDifferentials().isEmpty())
        assertTrue(sled.antiRollBars.isEmpty())
        assertEquals(listOf(true, true, false, false), sled.wheels.map { it.steerable })
        assertOffset(Vector3f(0.4f, -0.15f, 0.8f), sled.wheels[1])
    }

    @Test
    fun create_Kart_DrivesTheRearAxleThroughOneGear() {
        val kart = VehiclePresets.create(VehiclePreset.KART)

        assertEquals(listOf(2 to 3), kart.differentials.map { it.leftWheel to it.rightWheel })
        assertEquals(6f, kart.differentials[0].differentialRatio)
        assertEquals(listOf(1f), kart.transmission.gearRatios)
        assertTrue(kart.wheels.all { it.radius == 0.14f && !it.runner })
    }

    @Test
    fun create_OnOffsetBounds_FitsTheWheelsToThem() {
        val car = VehiclePresets.create(VehiclePreset.CAR, Vector3f(-0.5f, 0.2f, -2f), Vector3f(1.5f, 1f, 4f))

        // Centre x 0.5, half width 1, wheelbase 0.65 x 6 m around z 1
        assertOffset(Vector3f(-0.3f, 0.2f, 2.95f), car.wheels[0])
        assertOffset(Vector3f(1.3f, 0.2f, -0.95f), car.wheels[3])
    }

    @Test
    fun create_OnAShortChassis_ShrinksTheWheels() {
        val car = VehiclePresets.create(VehiclePreset.CAR, Vector3f(-0.3f, -0.1f, -0.4f), Vector3f(0.3f, 0.1f, 0.4f))

        assertTrue(car.wheels.all { it.radius == 0.2f }, "radius ${car.wheels[0].radius}")
    }

    @Test
    fun fitWheels_SixWheels_SpreadsThreeAxles_AndKeepsOtherSettings() {
        val vehicle = VehicleComponent(wheels = MutableList(6) { WheelConfig(radius = 0.5f, width = 0.3f) })

        val min = Vector3f(-1.5f, -0.5f, -4f)
        VehiclePresets.fitWheels(vehicle, min, Vector3f(1.5f, 0.5f, 4f), wheelbaseFraction = 0.5f)

        assertEquals(listOf(2f, 2f, 0f, 0f, -2f, -2f), vehicle.wheels.map { it.offset.z })
        assertEquals(listOf(-1.2f, 1.2f, -1.2f, 1.2f, -1.2f, 1.2f), vehicle.wheels.map { it.offset.x })
        assertTrue(vehicle.wheels.all { it.offset.y == -0.5f && it.radius == 0.5f })
    }

    @Test
    fun fitWheels_OddCount_PutsTheLastWheelOnTheCentreLine() {
        val trike = VehicleComponent(wheels = MutableList(3) { WheelConfig() })

        VehiclePresets.fitWheels(trike, Vector3f(-1f, 0f, -1f), Vector3f(1f, 0f, 1f), wheelbaseFraction = 1f)

        assertOffset(Vector3f(0f, 0f, -1f), trike.wheels[2])
        assertOffset(Vector3f(0.8f, 0f, 1f), trike.wheels[1])
    }

    @Test
    fun spec_ReturnsACopy_ThatDoesNotChangeThePreset() {
        val spec = VehiclePresets.spec(VehiclePreset.KART)
        spec.chassisHalfExtents.set(9f)
        spec.lateralFriction[1].y = 9f
        spec.transmission.gearRatios.add(9f)

        val again = VehiclePresets.spec(VehiclePreset.KART)
        assertFalse(again.chassisHalfExtents.x == 9f)
        assertFalse(again.lateralFriction[1].y == 9f)
        assertEquals(listOf(1f), again.transmission.gearRatios)
        val kart = VehiclePresets.create(VehiclePreset.KART)
        kart.wheels[0].lateralFriction[1].y = 7f
        assertFalse(kart.wheels[1].lateralFriction[1].y == 7f, "wheels share no curve")
    }

    @Test
    fun displayNames_AreTheEditorLabels() {
        assertEquals(listOf("Car", "Kart", "Sled on runners"), VehiclePreset.entries.map { it.displayName })
    }

    private fun assertOffset(expected: Vector3f, wheel: WheelConfig) {
        assertEquals(expected.x, wheel.offset.x, 1e-4f, "x of $wheel")
        assertEquals(expected.y, wheel.offset.y, 1e-4f, "y")
        assertEquals(expected.z, wheel.offset.z, 1e-4f, "z")
    }
}
