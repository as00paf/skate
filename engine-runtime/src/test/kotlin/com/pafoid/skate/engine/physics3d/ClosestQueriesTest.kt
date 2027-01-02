package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.cos
import kotlin.math.sin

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
        val hit = physics.raycast(from, to, layerMask = 1, excludeBody = body).orFail()
        assertSame(target, hit.gameObject)
        assertEquals(7.5f, hit.point.x, 1e-3f)
        assertEquals(-1f, hit.normal.x, 1e-3f, "the face towards the ray")
        assertEquals(7.5f / 20f, hit.fraction, 1e-4f)
        assertEquals(physics.raycastAll(from, to, 1, body).first(), hit)
        assertSame(excluded, physics.raycast(from, to).orFail().gameObject)
        val all = physics.raycastAll(from, to).map { it.gameObject?.name }
        assertEquals(listOf("Excluded", "Layer 2", "Target", "Behind"), all)
        assertSame(otherLayer, physics.raycast(from, to, layerMask = 2).orFail().gameObject)
        assertNull(physics.raycast(from, Vector3f(1f, 0f, 0f)), "a ray that ends before the first box")
    }

    @Test
    fun raycast_ShortOntoAWideThinFloor_HardlyEverMissesIt() = assertFloorIsHit(-0.3f) { from, to ->
        physics.raycast(from, to)?.gameObject?.name
    }

    @Test
    fun raycast_OntoAWideThinFloorAboveAnother_HardlyEverMissesIt() = assertFloorIsHit(-4f) { from, to ->
        physics.raycast(from, to)?.gameObject?.name
    }

    @Test
    fun raycastClosest_OntoAWideThinFloorAboveAnother_HardlyEverMissesIt() = assertFloorIsHit(-4f) { from, to ->
        physics.raycastClosest(from, to)?.let { if (it < 0.1f) "Floor" else "Below" }
    }

    @Test
    fun raycastAll_OntoAWideThinFloorAboveAnother_HardlyEverLeavesOneOut() = assertFloorIsHit(-4f) { from, to ->
        val names = physics.raycastAll(from, to).map { it.gameObject?.name }
        if (names == listOf("Floor", "Below")) "Floor" else names.toString()
    }

    /** Counts the rays down to [toY] for which [hit] does not name the upper of two floors. */
    private fun assertFloorIsHit(toY: Float, hit: (Vector3f, Vector3f) -> String?) {
        val floors = listOf(Vector3f(45f, 0.25f, 3f), Vector3f(45f, 0.25f, 135f), Vector3f(1.3f, 0.25f, 9f))
        val missed = floors.associateWith { half ->
            val middle = Vector3f(-61f, -half.y, -245f)
            val upper = floor("Floor", middle, half)
            val lower = floor("Below", Vector3f(middle).sub(0f, 3f, 0f), Vector3f(150f, 0.25f, 150f))
            physics.step(1f / 60f)
            val count = (0 until 2000).count { i ->
                val x = middle.x + half.x * 0.9f * sin(i * 0.37f)
                val z = middle.z + half.z * 0.9f * cos(i * 0.23f)
                hit(Vector3f(x, 0.1f, z), Vector3f(x, toY, z)) != "Floor"
            }
            physics.remove(upper)
            physics.remove(lower)
            count
        }
        assertTrue(missed.values.all { it <= 2 }, "of 2000 rays each: $missed")
    }

    private fun floor(name: String, middle: Vector3f, half: Vector3f) = GameObject(name).apply {
        addComponent(Transform(Vector3f(middle)))
        addComponent(RigidBody3D(0f))
        addComponent(BoxCollider3D(Vector3f(half)))
    }.also { physics.add(it) }

    @Test
    fun raycast_ShortOntoALargeBox_HitsItsSurfaceWithinAMillimetre() {
        box("Ground", 0f, half = 200f)
        physics.step(1f / 60f)

        val heights = List(200) { i ->
            val x = 20f + 0.37f * i
            physics.raycast(Vector3f(x, 200.7f, 0.31f * i), Vector3f(x, 199.8f, 0.31f * i)).orFail().point.y
        }

        assertEquals(200f, heights.min(), 1e-3f)
        assertEquals(200f, heights.max(), 1e-3f)
    }

    @Test
    fun raycast_OntoATurnedAndScaledBox_HitsWhereJoltDoes() {
        val jolt = PhysicsBackends.create(PhysicsBackend.JOLT).apply { setGravity(Vector3f()) }
        val turned = Transform(
            translation = Vector3f(3f, 1f, -2f),
            scale = Vector3f(2f, 1f, 0.5f),
            rotation = Vector3f(20f, 30f, 10f),
        )
        for (world in listOf(physics, jolt)) {
            world.add(
                GameObject("Box").apply {
                    addComponent(turned.copy())
                    addComponent(RigidBody3D(0f))
                    addComponent(BoxCollider3D(Vector3f(0.5f, 1f, 0.7f)))
                },
            )
            world.step(1f / 60f)
        }

        for (i in 0 until 40) {
            val angle = 0.157f * i
            val start = Vector3f(8f * cos(angle), 5f * sin(2.3f * angle), 8f * sin(angle)).add(turned.translation)
            val end = Vector3f(start).lerp(turned.translation, 1.5f)
            val expected = jolt.raycast(start, end).orFail()
            val hit = physics.raycast(start, end).orFail()
            assertEquals(0f, expected.point.distance(hit.point), 1e-3f, "point of ray $i")
            assertEquals(0f, expected.normal.distance(hit.normal), 1e-3f, "normal of ray $i")
        }
        jolt.destroy()
    }

    @Test
    fun shapeCast_RepeatedWithEqualShapes_GivesTheSameHitEachTime() {
        val wall = box("Wall", 5f)
        physics.step(1f / 60f)

        val hits = List(3) { physics.shapeCast(ColliderShape.Capsule(0.5f, 1e-3f, 1), from, to).orFail() }
        hits.forEach {
            assertSame(wall, it.gameObject)
            assertEquals(4f, it.point.x, 0.1f, "sphere centre at impact")
        }
        assertEquals(hits[0], hits[2])
        assertEquals(4.25f, physics.shapeCast(ColliderShape.Capsule(0.25f, 1e-3f, 1), from, to).orFail().point.x, 0.1f)
    }

    @Test
    fun shapeCast_ABoxWhoseVectorTheCallerChangesLater_IsNotServedFromTheOldEntry() {
        box("Wall", 5f)
        physics.step(1f / 60f)
        val half = Vector3f(0.5f)
        val shape = ColliderShape.Box(half)

        assertEquals(4f, physics.shapeCast(shape, from, to).orFail().point.x, 0.1f)
        half.set(1f)
        assertEquals(3.5f, physics.shapeCast(shape, from, to).orFail().point.x, 0.1f)
        half.set(0.5f)
        assertEquals(4f, physics.shapeCast(shape, from, to).orFail().point.x, 0.1f)
    }

    @Test
    fun queries_AfterManyDistinctProbeShapes_StillHit() {
        val wall = box("Wall", 5f)
        physics.step(1f / 60f)
        for (i in 1..100) {
            val radius = 0.1f + i * 0.004f
            val hit = physics.shapeCast(ColliderShape.Capsule(radius, 1e-3f, 1), from, to).orFail()
            assertSame(wall, hit.gameObject)
            assertEquals(4.5f - radius, hit.point.x, 0.1f, "radius $radius")
        }
    }
}
