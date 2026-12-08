package com.pafoid.skate.engine.physics3d.jolt

import com.github.stephengold.joltjni.LinearCurve
import com.github.stephengold.joltjni.Vec3
import com.github.stephengold.joltjni.VehicleEngineSettings
import com.github.stephengold.joltjni.WheelSettingsWv
import com.github.stephengold.joltjni.WheeledVehicleControllerSettings
import com.github.stephengold.joltjni.enumerate.ESpringMode
import com.github.stephengold.joltjni.enumerate.ETransmissionMode
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CurvePoint
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TransmissionMode
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleAntiRollBar
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleDifferential
import com.pafoid.skate.engine.ecs.components.VehicleEngine
import com.pafoid.skate.engine.ecs.components.VehicleTransmission
import com.pafoid.skate.engine.ecs.components.WheelConfig
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-19c: [JoltVehicle] maps every VehicleComponent field onto Jolt's settings and frees what it owns. */
class JoltVehicleTest {

    private fun points(curve: LinearCurve) = (0 until curve.countPoints()).map { CurvePoint(curve.getPointX(it), curve.getPointY(it)) }

    private fun vec(read: (Vec3) -> Unit) = Vec3().also(read).let { Vector3f(it.x, it.y, it.z) }

    /** Every field away from its default, so a field left unmapped shows. */
    private fun customCar() = VehicleComponent(
        wheels = mutableListOf(
            WheelConfig(
                Vector3f(-0.7f, -0.2f, 1.1f), radius = 0.3f, steerable = true, width = 0.25f, inertia = 1.1f,
                angularDamping = 0.3f, maxBrakeTorque = 1200f, maxHandBrakeTorque = 0f, suspensionMinLength = 0.2f,
                suspensionMaxLength = 0.45f, suspensionFrequency = 1.8f, suspensionDampingRatio = 0.6f,
                longitudinalFriction = mutableListOf(CurvePoint(0f, 0f), CurvePoint(0.1f, 1.5f)),
                lateralFriction = mutableListOf(CurvePoint(0f, 0f), CurvePoint(5f, 1.3f), CurvePoint(30f, 0.9f)),
            ),
            WheelConfig(Vector3f(0.7f, -0.2f, 1.1f), steerable = true, driven = true),
            WheelConfig(Vector3f(-0.7f, -0.2f, -1.1f), driven = true),
        ),
        engine = VehicleEngine(
            maxTorque = 320f, minRpm = 900f, maxRpm = 7000f, inertia = 0.3f, angularDamping = 0.1f,
            torqueCurve = mutableListOf(CurvePoint(0f, 0.5f), CurvePoint(1f, 1f)),
        ),
        transmission = VehicleTransmission(
            mode = TransmissionMode.MANUAL, gearRatios = mutableListOf(3f, 2f, 1f), reverseGearRatios = mutableListOf(-3f, -2f),
            switchTime = 0.4f, clutchReleaseTime = 0.2f, switchLatency = 0.6f, shiftUpRpm = 5000f, shiftDownRpm = 1500f,
            clutchStrength = 12f,
        ),
        differentials = mutableListOf(
            VehicleDifferential(1, -1, differentialRatio = 4f, leftRightSplit = 0.4f, limitedSlipRatio = 2f, engineTorqueRatio = 0.6f),
            VehicleDifferential(2, 7, engineTorqueRatio = 0.4f),
        ),
        differentialLimitedSlipRatio = 1.8f,
        antiRollBars = mutableListOf(VehicleAntiRollBar(0, 1, 2500f), VehicleAntiRollBar(2, 9, 100f)),
        maxSteerAngle = 0.6f,
        maxPitchRollAngle = 1f,
    )

    @Test
    fun settingsFor_MapsEveryField() {
        assertTrue(JoltRuntime.ensureLoaded(), JoltRuntime.failure)
        val car = customCar()

        val settings = JoltVehicle.settingsFor(car)
        try {
            assertEquals(Vector3f(0f, 1f, 0f), vec(settings::getUp))
            assertEquals(Vector3f(0f, 0f, 1f), vec(settings::getForward))
            assertEquals(1f, settings.maxPitchRollAngle)
            assertEquals(3, settings.numWheels)
            val w = settings.getWheel(0) as WheelSettingsWv
            assertEquals(Vector3f(-0.7f, -0.2f, 1.1f), vec(w::getPosition))
            assertEquals(0.3f, w.radius)
            assertEquals(0.25f, w.width)
            assertEquals(0.2f, w.suspensionMinLength)
            assertEquals(0.45f, w.suspensionMaxLength)
            assertEquals(ESpringMode.FrequencyAndDamping, w.suspensionSpring.mode)
            assertEquals(1.8f, w.suspensionSpring.frequency)
            assertEquals(0.6f, w.suspensionSpring.damping)
            assertEquals(1.1f, w.inertia)
            assertEquals(0.3f, w.angularDamping)
            assertEquals(0.6f, w.maxSteerAngle, "steerable wheels turn to the vehicle's max steer angle")
            assertEquals(1200f, w.maxBrakeTorque)
            assertEquals(0f, w.maxHandBrakeTorque)
            assertEquals(car.wheels[0].longitudinalFriction, points(w.longitudinalFriction))
            assertEquals(car.wheels[0].lateralFriction, points(w.lateralFriction))
            assertEquals(0f, (settings.getWheel(2) as WheelSettingsWv).maxSteerAngle, "fixed wheels do not steer")

            assertEquals(1, settings.numAntiRollBars, "the bar to a missing wheel is dropped")
            val bar = settings.getAntiRollBar(0)
            assertEquals(listOf(0, 1), listOf(bar.leftWheel, bar.rightWheel))
            assertEquals(2500f, bar.stiffness)

            val controller = settings.controller as WheeledVehicleControllerSettings
            val engine = controller.engine
            assertEquals(320f, engine.maxTorque)
            assertEquals(900f, engine.minRpm)
            assertEquals(7000f, engine.maxRpm)
            assertEquals(0.3f, engine.inertia)
            assertEquals(0.1f, engine.angularDamping)
            // jolt-jni asserts on curves read through a nested, non-owning view: read them from an owning copy
            VehicleEngineSettings(engine).use { assertEquals(car.engine.torqueCurve, points(it.normalizedTorque)) }
            val t = controller.transmission
            assertEquals(ETransmissionMode.Manual, t.mode)
            assertArrayEquals(floatArrayOf(3f, 2f, 1f), t.gearRatios)
            assertArrayEquals(floatArrayOf(-3f, -2f), t.reverseGearRatios)
            assertEquals(0.4f, t.switchTime)
            assertEquals(0.2f, t.clutchReleaseTime)
            assertEquals(0.6f, t.switchLatency)
            assertEquals(5000f, t.shiftUpRpm)
            assertEquals(1500f, t.shiftDownRpm)
            assertEquals(12f, t.clutchStrength)
            assertEquals(2, controller.numDifferentials)
            val d = controller.getDifferential(0)
            assertEquals(listOf(1, -1), listOf(d.leftWheel, d.rightWheel))
            assertEquals(4f, d.differentialRatio)
            assertEquals(0.4f, d.leftRightSplit)
            assertEquals(2f, d.limitedSlipRatio)
            assertEquals(0.6f, d.engineTorqueRatio)
            val d2 = controller.getDifferential(1)
            assertEquals(listOf(2, -1), listOf(d2.leftWheel, d2.rightWheel), "a missing wheel index becomes -1")
            assertEquals(1.8f, controller.differentialLimitedSlipRatio)
        } finally {
            settings.close()
        }
    }

    @Test
    fun settingsFor_DefaultCar_GetsOneDifferentialOnTheDrivenRearWheels() {
        assertTrue(JoltRuntime.ensureLoaded(), JoltRuntime.failure)
        val settings = JoltVehicle.settingsFor(VehicleComponent())
        try {
            val controller = settings.controller as WheeledVehicleControllerSettings
            assertEquals(1, controller.numDifferentials)
            assertEquals(listOf(2, 3), controller.getDifferential(0).let { listOf(it.leftWheel, it.rightWheel) })
            assertEquals(ETransmissionMode.Auto, controller.transmission.mode)
            assertEquals(2, settings.numAntiRollBars)
        } finally {
            settings.close()
        }
    }

    @Test
    fun vehicle_IsRebuiltOnEdits_RemovedWithItsBody_AndFreedWithTheWorld() {
        val world = PhysicsBackends.create(PhysicsBackend.JOLT) as JoltPhysics3D
        try {
            world.add(GameObject("Ground").apply {
                addComponent(Transform(Vector3f(0f, -0.5f, 0f)))
                addComponent(RigidBody3D(0f, BodyType.Static))
                addComponent(BoxCollider3D(Vector3f(50f, 0.5f, 50f)))
            })
            val vehicle = VehicleComponent()
            val car = GameObject("Car").apply {
                addComponent(Transform(Vector3f(0f, 1.2f, 0f)))
                addComponent(RigidBody3D(1000f))
                addComponent(BoxCollider3D(Vector3f(1f, 0.3f, 1.8f)))
                addComponent(vehicle)
            }
            world.add(car)
            val bodiesOnly = world.ownedNativeObjects().size

            assertTrue(world.driveVehicle(car, vehicle))
            repeat(60) {
                world.driveVehicle(car, vehicle)
                world.step(1f / 60f)
                world.readVehicle(car, vehicle)
            }
            assertTrue(vehicle.wheelStates.all { it.grounded }, "the wheels touch the ground")
            assertTrue(vehicle.engineRpm >= vehicle.engine.minRpm)
            val first = world.ownedNativeObjects().drop(bodiesOnly)
            assertEquals(3, first.size, "constraint, its reference and the ray tester")

            vehicle.maxSteerAngle = 0.3f
            world.driveVehicle(car, vehicle)
            assertTrue(first.none { it.hasAssignedNativeObject() }, "an edit rebuilds the vehicle and frees the old one")
            val second = world.ownedNativeObjects().drop(bodiesOnly)
            assertEquals(3, second.size)

            world.removeVehicle(car)
            assertTrue(second.none { it.hasAssignedNativeObject() })
            assertEquals(bodiesOnly, world.ownedNativeObjects().size)

            assertTrue(world.driveVehicle(car, vehicle))
            val third = world.ownedNativeObjects().drop(bodiesOnly)
            world.destroy()
            assertTrue(third.none { it.hasAssignedNativeObject() }, "destroying the world frees its vehicles")
            assertFalse(world.driveVehicle(car, vehicle))
        } finally {
            world.destroy()
        }
    }
}
