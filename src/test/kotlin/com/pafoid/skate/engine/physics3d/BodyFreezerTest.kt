package com.pafoid.skate.engine.physics3d

import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/** PHY-28: frozen bodies stay put and resume with their velocity, on every backend. */
class BodyFreezerTest {
    companion object {
        @JvmStatic
        fun backends(): List<PhysicsBackend> = PhysicsBackends.core() + PhysicsBackend.SIMPLE
    }

    private lateinit var physics: IPhysics3D
    private val dt = 1f / 60f

    @AfterEach
    fun tearDown() {
        if (::physics.isInitialized) physics.destroy()
    }

    private fun movingBox(backend: PhysicsBackend): IRigidBodyHandle {
        physics = PhysicsBackends.create(backend)
        return physics.createRigidBody(ColliderShape.Box(Vector3f(0.5f)), 5f).apply {
            setLocation(Vector3f(0f, 50f, 0f))
            linearVelocity = Vector3f(3f, -4f, 1f)
        }
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun frozenBody_StaysPut_AndResumesWithItsVelocity(backend: PhysicsBackend) {
        val box = movingBox(backend)
        val freezer = BodyFreezer()
        assertTrue(freezer.freeze(box))
        assertFalse(freezer.freeze(box), "already frozen")
        val at = box.getLocation(Vector3f())

        repeat(60) {
            box.linearVelocity = Vector3f(0f, -20f, 0f) // a controller pushing meanwhile
            freezer.hold()
            physics.step(dt)
        }
        val held = box.getLocation(Vector3f())
        assertEquals(0f, held.distance(at), 1e-3f, "$backend: frozen body moved to $held from $at")

        assertTrue(freezer.unfreeze(box))
        assertFalse(box.isKinematic, "$backend: dynamic again")
        val v = box.linearVelocity
        assertEquals(3f, v.x, 1e-3f, "$backend: resumed velocity $v")
        assertEquals(-4f, v.y, 1e-3f, "$backend: resumed velocity $v")
        assertEquals(1f, v.z, 1e-3f, "$backend: resumed velocity $v")
        physics.step(dt)
        val after = box.getLocation(Vector3f())
        assertTrue(after.x > held.x && after.y < held.y, "$backend: moving again, $held -> $after")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun staticAndKinematicBodies_AreNeverFrozen_AndReleaseRestartsAtRest(backend: PhysicsBackend) {
        val box = movingBox(backend)
        val freezer = BodyFreezer()
        val ground = physics.createRigidBody(ColliderShape.Box(Vector3f(5f, 0.5f, 5f)), 0f)
        assertFalse(freezer.freeze(ground), "$backend: static")
        box.isKinematic = true
        assertFalse(freezer.freeze(box), "$backend: kinematic")
        box.isKinematic = false

        freezer.freeze(box)
        assertTrue(freezer.release(box))
        assertFalse(box.isKinematic)
        assertEquals(0f, box.linearVelocity.length(), 1e-4f, "$backend: released at rest")
        assertEquals(0, freezer.size)
    }
}
