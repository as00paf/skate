package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/**
 * Bullet's closest-hit ray and the shape cast reuse their scratch state (result lists, transforms, probe
 * shapes) instead of allocating per call. These pin the results that reuse must not change.
 */
class ClosestQueriesTest {
    private val physics = PhysicsBackends.create(PhysicsBackend.BULLET).apply { setGravity(Vector3f()) }

    @AfterEach
    fun tearDown() = physics.destroy()

    private fun box(name: String, x: Float, half: Float = 0.5f, configure: RigidBody3D.() -> Unit = {}) =
        GameObject(name).apply {
            addComponent(Transform(Vector3f(x, 0f, 0f)))
            addComponent(RigidBody3D(0f).apply(configure))
            addComponent(BoxCollider3D(Vector3f(half)))
        }.also { physics.add(it) }

    private val from = Vector3f()
    private val to = Vector3f(20f, 0f, 0f)

    @Test
    fun raycast_IsTheNearestHitThatPassesTheFilters_AsRaycastAllsFirst() {
        box("Trigger", 2f) { isTrigger = true }
        val excluded = box("Excluded", 4f)
        val otherLayer = box("Layer 2", 6f) { collisionLayer = 2 }
        val target = box("Target", 8f)
        box("Behind", 10f)
        physics.step(1f / 60f)

        val body = excluded.getComponent<RigidBody3D>()
        val hit = physics.raycast(from, to, layerMask = 1, excludeBody = body)!!
        assertSame(target, hit.gameObject)
        assertEquals(7.5f, hit.point.x, 1e-3f)
        assertEquals(-1f, hit.normal.x, 1e-3f, "the face towards the ray")
        assertEquals(7.5f / 20f, hit.fraction, 1e-4f)
        assertEquals(physics.raycastAll(from, to, 1, body).first(), hit)
        // Unfiltered: the excluded box and the other layer count, the trigger never does
        assertSame(excluded, physics.raycast(from, to)!!.gameObject)
        val all = physics.raycastAll(from, to).map { it.gameObject?.name }
        assertEquals(listOf("Excluded", "Layer 2", "Target", "Behind"), all)
        assertSame(otherLayer, physics.raycast(from, to, layerMask = 2)!!.gameObject)
        assertNull(physics.raycast(from, Vector3f(1f, 0f, 0f)), "a ray that ends before the first box")
    }

    @Test
    fun shapeCast_RepeatedWithEqualShapes_GivesTheSameHitEachTime() {
        val wall = box("Wall", 5f)
        physics.step(1f / 60f)

        val hits = List(3) { physics.shapeCast(ColliderShape.Capsule(0.5f, 1e-3f, 1), from, to)!! }
        hits.forEach {
            assertSame(wall, it.gameObject)
            assertEquals(4f, it.point.x, 0.1f, "sphere centre at impact")
        }
        assertEquals(hits[0], hits[2])
        // A smaller sphere is a different probe, not the cached one
        assertEquals(4.25f, physics.shapeCast(ColliderShape.Capsule(0.25f, 1e-3f, 1), from, to)!!.point.x, 0.1f)
    }

    @Test
    fun shapeCast_ABoxWhoseVectorTheCallerChangesLater_IsNotServedFromTheOldEntry() {
        box("Wall", 5f)
        physics.step(1f / 60f)
        val half = Vector3f(0.5f)
        val shape = ColliderShape.Box(half)

        assertEquals(4f, physics.shapeCast(shape, from, to)!!.point.x, 0.1f)
        // The caller reuses its vector: the probe is now a 1 m half-extent box, so it stops 0.5 m earlier
        half.set(1f)
        assertEquals(3.5f, physics.shapeCast(shape, from, to)!!.point.x, 0.1f)
        half.set(0.5f)
        assertEquals(4f, physics.shapeCast(shape, from, to)!!.point.x, 0.1f)
    }

    @Test
    fun queries_AfterManyDistinctProbeShapes_StillHit() {
        val wall = box("Wall", 5f)
        physics.step(1f / 60f)
        // More distinct radii than the cache holds: it is cleared, never wrong
        for (i in 1..100) {
            val radius = 0.1f + i * 0.004f
            val hit = physics.shapeCast(ColliderShape.Capsule(radius, 1e-3f, 1), from, to)!!
            assertSame(wall, hit.gameObject)
            assertEquals(4.5f - radius, hit.point.x, 0.1f, "radius $radius")
        }
    }
}
