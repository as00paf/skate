package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleWheelComponent
import com.pafoid.skate.engine.ecs.components.WheelConfig
import com.pafoid.skate.engine.ecs.components.WheelState
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.toRadiansF
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.PI

/** PHY-61: wheel child objects follow their vehicle's wheel states, on every backend. */
class VehicleWheelVisualsTest {
    private val worlds = ArrayList<IPhysics3D>()

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    // --- the pose, from a wheel's config and state ---

    private val config = WheelConfig(Vector3f(-0.8f, -0.3f, 1.2f), suspensionMinLength = 0.3f, suspensionMaxLength = 0.5f)

    private fun pose(state: WheelState, visual: VehicleWheelComponent = VehicleWheelComponent(), parentScale: Vector3f? = null) =
        Transform().also { VehicleWheelVisuals.pose(config, state, visual, parentScale, it) }

    private fun Transform.quaternion() =
        Quaternionf().rotationXYZ(rotation.x.toRadiansF(), rotation.y.toRadiansF(), rotation.z.toRadiansF())

    private fun assertDirection(expected: Vector3f, actual: Vector3f) { // component-wise, 1e-4
        assertEquals(expected.x, actual.x, 1e-4f, "$actual")
        assertEquals(expected.y, actual.y, 1e-4f, "$actual")
        assertEquals(expected.z, actual.z, 1e-4f, "$actual")
    }

    @Test
    fun Pose_SitsAtTheMount_DownTheSuspensionLessItsCompression() {
        assertDirection(Vector3f(-0.8f, -0.8f, 1.2f), pose(WheelState()).translation) // drooping: full extension
        val loaded = pose(WheelState().apply { compression = 0.15f }).translation
        assertEquals(-0.65f, loaded.y, 1e-5f, "15 cm up the suspension")
        val fixed = pose(WheelState().apply { compression = 0.15f }, VehicleWheelComponent(followSuspension = false)).translation
        assertEquals(-0.8f, fixed.y, 1e-5f, "not following: stays at full extension")
        // Under a scaled chassis the local position is divided back, so the wheel still lands at the mount
        val scaled = pose(WheelState(), parentScale = Vector3f(2f, 0.5f, 4f)).translation
        assertDirection(Vector3f(-0.4f, -1.6f, 0.3f), scaled)
    }

    @Test
    fun Pose_SteersRightTowardMinusX_AndARollForwardSpinsTheTopForward() {
        val right = pose(WheelState().apply { steerAngle = 0.5f }).quaternion()
        // Forward (+Z) turns toward −X, the chassis's right side
        assertDirection(Vector3f(-kotlin.math.sin(0.5f), 0f, kotlin.math.cos(0.5f)), Vector3f(0f, 0f, 1f).rotate(right))

        val rolled = pose(WheelState().apply { rotationAngle = (PI / 2).toFloat() }).quaternion()
        assertDirection(Vector3f(0f, 0f, 1f), Vector3f(0f, 1f, 0f).rotate(rolled))
        assertDirection(Vector3f(1f, 0f, 0f), Vector3f(1f, 0f, 0f).rotate(rolled))

        val still = pose(WheelState().apply { steerAngle = 0.5f; rotationAngle = 1f }, VehicleWheelComponent(followSteering = false, spin = false))
        assertEquals(Vector3f(), still.rotation)
    }

    @Test
    fun Pose_AppliesTheRestRotationBeforeSteeringAndSpin() {
        // A cylinder standing on Y, laid on its side: its axis becomes the axle (X), then steering turns the axle
        val visual = VehicleWheelComponent(restRotation = Vector3f(0f, 0f, 90f))
        val axis = Vector3f(0f, 1f, 0f).rotate(pose(WheelState(), visual).quaternion())
        assertDirection(Vector3f(-1f, 0f, 0f), axis)
        val steered = Vector3f(0f, 1f, 0f).rotate(pose(WheelState().apply { steerAngle = 0.5f }, visual).quaternion())
        assertDirection(Vector3f(-kotlin.math.cos(0.5f), 0f, -kotlin.math.sin(0.5f)), steered)
        // Spinning about the axle leaves the axle where it is
        val spun = Vector3f(0f, 1f, 0f).rotate(pose(WheelState().apply { rotationAngle = 1.3f }, visual).quaternion())
        assertDirection(Vector3f(-1f, 0f, 0f), spun)
    }

    // --- the simulation, on every backend ---

    private inner class Rig(backend: PhysicsBackend) {
        val vehicle = VehicleComponent()
        val body = RigidBody3D(1000f)
        val scene = Scene()
        val system: PhysicsSystem
        val wheels: List<GameObject>

        init {
            scene.addChild(GameObject("Ground").apply {
                addComponent(Transform().apply { translation.set(0f, -0.5f, 0f) })
                addComponent(RigidBody3D(0f, BodyType.Static))
                addComponent(BoxCollider3D(Vector3f(50f, 0.5f, 50f)))
            })
            val car = GameObject("Car").apply {
                addComponent(Transform().apply { translation.set(0f, 1.2f, 0f) })
                addComponent(body)
                // Simple collides a dynamic body as its bounding sphere: a small chassis box keeps it off the ground
                addComponent(BoxCollider3D(if (backend == PhysicsBackend.SIMPLE) Vector3f(0.2f, 0.1f, 0.2f) else Vector3f(1f, 0.3f, 1.8f)))
                addComponent(vehicle)
            }
            wheels = vehicle.wheels.indices.map { i ->
                GameObject("Wheel $i").apply {
                    addComponent(Transform().apply { translation.set(9f, 9f, 9f) })
                    addComponent(VehicleWheelComponent(wheel = i))
                }.also { car.addChild(it) }
            }
            scene.addChild(car)
            system = PhysicsSystem(mockk(relaxed = true), null, PhysicsBackends.create(backend).also { worlds += it })
            SystemManager().apply { addSystem(system); loadScene(scene); start() }
            scene.start()
        }

        fun step(n: Int = 1) = repeat(n) {
            system.fixedUpdate(DT)
            system.onFrame(DT, 1f)
        }

        fun wheel(i: Int) = wheels[i].getComponent<Transform>()!!
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun WheelObjects_CompressSteerAndSpinWithTheSimulation(backend: PhysicsBackend) {
        val rig = Rig(backend)
        val front = rig.vehicle.wheels[0]
        assertEquals(Vector3f(9f, 9f, 9f), rig.wheel(0).translation, "not moved before the first step")

        rig.step()
        assertEquals(front.offset.y - front.suspensionMaxLength, rig.wheel(0).translation.y, 1e-4f, "$backend: drooping in the air")
        assertEquals(front.offset.x, rig.wheel(0).translation.x, 1e-5f)
        assertEquals(front.offset.z, rig.wheel(0).translation.z, 1e-5f)

        rig.step(240)
        rig.vehicle.wheels.indices.forEach { i ->
            val state = rig.vehicle.wheelStates[i]
            assertTrue(state.grounded && state.compression > 0.01f, "$backend: wheel $i rests on its spring: ${state.compression}")
            val y = rig.vehicle.wheels[i].offset.y - rig.vehicle.wheels[i].suspensionMaxLength + state.compression
            assertEquals(y, rig.wheel(i).translation.y, 1e-4f, "$backend: wheel $i is up its suspension")
        }

        rig.vehicle.steering = 1f
        rig.step(30)
        val steer = rig.vehicle.wheelStates[0].steerAngle
        assertTrue(steer > 0.3f, "$backend: the front wheel steers right: $steer")
        assertEquals(-Math.toDegrees(steer.toDouble()).toFloat(), rig.wheel(0).rotation.y, 0.5f, "$backend: turned about Y")
        assertEquals(0f, rig.wheel(2).rotation.y, 1e-3f, "$backend: the rear wheel does not steer")

        rig.vehicle.steering = 0f
        rig.vehicle.throttle = 1f
        rig.step(60)
        var turned = 0f
        repeat(10) {
            val before = rig.vehicle.wheelStates[2].rotationAngle
            val top = Vector3f(0f, 1f, 0f).rotate(rig.wheel(2).quaternion())
            rig.step()
            val after = rig.vehicle.wheelStates[2].rotationAngle
            turned += ((after - before + 2 * PI.toFloat()) % (2 * PI.toFloat()))
            // The visual matches the state, and its top moves forward as the car drives forward
            val expected = Quaternionf().rotationX(after)
            assertDirection(Vector3f(0f, 1f, 0f).rotate(expected), Vector3f(0f, 1f, 0f).rotate(rig.wheel(2).quaternion()))
            val now = Vector3f(0f, 1f, 0f).rotate(rig.wheel(2).quaternion())
            assertTrue(Vector3f(top).cross(now).x > 0f, "$backend: spun about +X (top forward): $top -> $now")
        }
        assertTrue(rig.body.linearVelocity.z > 1f, "$backend: the car drives forward")
        assertTrue(rig.vehicle.wheelStates[2].angularVelocity > 0f, "$backend: the rear wheel rolls forward")
        assertTrue(turned > 0.2f, "$backend: the rear wheel spun $turned rad in 10 steps")
    }

    private companion object {
        const val DT = 1f / 60f
    }
}
