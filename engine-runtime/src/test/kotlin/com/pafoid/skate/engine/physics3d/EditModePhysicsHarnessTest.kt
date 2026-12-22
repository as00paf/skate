package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

class EditModePhysicsHarnessTest {

    /** A 2 m x 1 m x 2 m static slab whose top is at y = 1 when it stands at [at]. */
    private fun slab(at: Vector3f) = GameObject("Slab")
        .addComponent(Transform(Vector3f(at)))
        .addComponent(RigidBody3D(0f, BodyType.Static))
        .addComponent(BoxCollider3D(Vector3f(1f, 0.5f, 1f)))

    private fun IPhysics3D.downAt(x: Float) = raycast(Vector3f(x, 10f, 0f), Vector3f(x, -10f, 0f))

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun editMode_MovedStaticBody_FollowsAfterOneFrame(backend: PhysicsBackend) {
        val slab = slab(Vector3f(0f, 0.5f, 0f))
        EditModePhysicsHarness(slab, backend = backend).use { h ->
            h.frame()
            assertNotNull(h.world.downAt(0f))
            assertNull(h.world.downAt(5f))

            slab.requireComponent<Transform>().translation.set(5f, 2.5f, 0f)
            h.frame()

            assertNull(h.world.downAt(0f), "the slab left its old place")
            val hit = h.world.downAt(5f)
            assertNotNull(hit, "the slab is at its new place")
            assertEquals(3f, hit.orFail().point.y, 0.05f)
            assertEquals(1, h.physics.worldBodyCount)
        }
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun editMode_AddedThenRemovedObject_GainsAndLosesBody(backend: PhysicsBackend) {
        EditModePhysicsHarness(slab(Vector3f(0f, 0.5f, 0f)), backend = backend).use { h ->
            h.frame()
            val crate = slab(Vector3f(5f, 0.5f, 0f))

            h.add(crate)
            assertEquals(2, h.physics.worldBodyCount)
            assertNotNull(h.world.downAt(5f))

            h.remove(crate)
            assertEquals(1, h.physics.worldBodyCount)
            assertNull(h.world.downAt(5f))
        }
    }
}
