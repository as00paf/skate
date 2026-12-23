package com.pafoid.skate.engine.net

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.simple.SimpleBody
import com.pafoid.skate.engine.requireComponent
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RigidBodyNetBodiesTest {
    private fun withBody(bodyType: BodyType = BodyType.Dynamic, mass: Float = 2f): Pair<GameObject, SimpleBody> {
        val handle = SimpleBody(mass, 0.5f)
        val go = GameObject("car")
        go.addComponent(Transform())
        go.addComponent(RigidBody3D(mass = mass, bodyType = bodyType).also { it.rawBody = handle })
        return go to handle
    }

    @Test
    fun SetSimulated_SwitchesTheKinematicFlagAtRuntime() {
        val (go, handle) = withBody()
        RigidBodyNetBodies.setSimulated(go, false)
        assertTrue(handle.isKinematic)
        RigidBodyNetBodies.setSimulated(go, true)
        assertFalse(handle.isKinematic)
    }

    @Test
    fun SetSimulated_LeavesStaticAndDeclaredKinematicBodiesAlone() {
        val (kinematic, kHandle) = withBody(BodyType.Kinematic)
        kHandle.isKinematic = true
        RigidBodyNetBodies.setSimulated(kinematic, true)
        assertTrue(kHandle.isKinematic)
        val (static, sHandle) = withBody(BodyType.Static, mass = 0f)
        RigidBodyNetBodies.setSimulated(static, false)
        assertFalse(sHandle.isKinematic)
        RigidBodyNetBodies.setSimulated(GameObject("no body"), false) // nothing to do
    }

    @Test
    fun Place_MovesTheBodyToTheTransform() {
        val (go, handle) = withBody()
        val t = go.requireComponent<Transform>()
        t.translation.set(1f, 2f, 3f)
        t.rotation.set(0f, 90f, 0f)
        RigidBodyNetBodies.place(go)
        assertEquals(Vector3f(1f, 2f, 3f), handle.getLocation(Vector3f()))
        val expected = Quaternionf().rotationY((PI / 2).toFloat())
        assertTrue(handle.getRotation(Quaternionf()).equals(expected, 1e-5f))
    }

    @Test
    fun Velocities_RoundTripThroughTheBody() {
        val (go, _) = withBody()
        RigidBodyNetBodies.setVelocity(go, Vector3f(5f, 0f, 1f), Vector3f(0f, 2f, 0f))
        val linear = Vector3f()
        val angular = Vector3f()
        RigidBodyNetBodies.velocity(go, linear, angular)
        assertEquals(Vector3f(5f, 0f, 1f), linear)
        assertEquals(Vector3f(0f, 2f, 0f), angular)
    }
}
