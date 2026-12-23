package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.PI

class VehicleAerodynamicsTest {

    private fun force(vehicle: VehicleComponent, velocity: Vector3f, rotation: Quaternionf = Quaternionf()) =
        VehicleAerodynamics.force(vehicle, velocity, rotation, DT / 1000f, Vector3f())

    @Test
    fun Default_HasNoForce() = assertEquals(Vector3f(), force(VehicleComponent(), Vector3f(3f, 0f, 60f)))

    @Test
    fun Drag_GrowsWithTheSquareOfTheSpeed_AgainstTheMotion() {
        val f = force(VehicleComponent(airDrag = 0.4f), Vector3f(0f, 0f, 50f))

        assertEquals(-1000f, f.z, 1f)
        assertEquals(0f, f.x + f.y)
    }

    @Test
    fun HugeDrag_StopsTheVehicleAtMost() {
        val f = force(VehicleComponent(airDrag = 1e6f), Vector3f(0f, 0f, 50f))

        assertTrue(50f + f.z * DT / 1000f in 0f..1f, "speed after one step ${50f + f.z * DT / 1000f}")
    }

    @Test
    fun Downforce_PressesAlongTheChassis_FromForwardSpeedOnly() {
        val vehicle = VehicleComponent(downforce = 2f)
        val onItsSide = Quaternionf().rotationZ(PI.toFloat() / 2f)

        assertEquals(-5000f, force(vehicle, Vector3f(0f, 0f, 50f)).y, 1f)
        assertEquals(5000f, force(vehicle, Vector3f(0f, 0f, 50f), onItsSide).x, 1f, "down is the chassis's")
        assertEquals(0f, force(vehicle, Vector3f(50f, 0f, 0f)).length(), 1e-3f, "sideways")
    }

    @Test
    fun ParkedVehicle_IsLeftAlone() =
        assertEquals(0f, force(VehicleComponent(airDrag = 5f, downforce = 5f), Vector3f(0f, 0f, 0.3f)).length())

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun CoastingVehicle_IsSlowedByDrag_AndLoadedByDownforce(backend: PhysicsBackend) {
        val plain = coast(backend, VehicleComponent())
        val dragged = coast(backend, VehicleComponent(airDrag = 2f))
        val pressed = coast(backend, VehicleComponent(downforce = 3f))

        val expectedLoss = 2f * 30f * 30f / 1000f
        val loss = plain.speed - dragged.speed
        assertEquals(expectedLoss, loss, expectedLoss * 0.25f, "$backend: m/s lost to the air in 1 s")
        assertEquals(3f * 28f * 28f, pressed.load - plain.load, 500f, "$backend: wheel load")
    }

    private class Coast(val speed: Float, val load: Float)

    private fun coast(backend: PhysicsBackend, vehicle: VehicleComponent): Coast {
        val half = if (backend == PhysicsBackend.SIMPLE) Vector3f(0.2f, 0.1f, 0.2f) else Vector3f(1f, 0.3f, 1.8f)
        val body = RigidBody3D(1000f)
        val scene = Scene()
        scene.addChild(GameObject("Ground").apply {
            addComponent(Transform().apply { translation.set(0f, -0.5f, 0f) })
            addComponent(RigidBody3D(0f, BodyType.Static))
            addComponent(BoxCollider3D(Vector3f(100f, 0.5f, 100f)))
        })
        scene.addChild(GameObject("Car").apply {
            addComponent(Transform().apply { translation.set(0f, 1.2f, -50f) })
            addComponent(body)
            addComponent(BoxCollider3D(half))
            addComponent(vehicle)
        })
        val system = PhysicsSystem(mockk(relaxed = true), null, PhysicsBackends.create(backend))
        SystemManager().apply {
            addSystem(system)
            loadScene(scene)
            start()
        }
        scene.start()
        repeat(120) { system.fixedUpdate(DT) }
        body.linearVelocity = Vector3f(0f, 0f, 30f)
        var load = 0f
        repeat(60) {
            system.fixedUpdate(DT)
            if (it >= 30) load += vehicle.wheelStates.map { w -> w.load }.sum() / 30f
        }
        return Coast(body.linearVelocity.z, load)
    }

    private companion object {
        const val DT = 1f / 60f
    }
}
