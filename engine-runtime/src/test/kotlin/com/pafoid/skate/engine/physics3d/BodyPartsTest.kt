package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.simple.SimplePhysics3D
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.abs

class BodyPartsTest {
    private var world: IPhysics3D? = null

    @AfterEach
    fun tearDown() {
        world?.destroy()
    }

    private fun create(backend: PhysicsBackend): IPhysics3D =
        (if (backend == PhysicsBackend.SIMPLE) SimplePhysics3D() else PhysicsBackends.create(backend)).also {
            it.setGravity(Vector3f())
            world = it
        }

    private fun IPhysics3D.box(name: String, x: Float): GameObject = GameObject(name)
        .addComponent(Transform(Vector3f(x, 0f, 0f)))
        .addComponent(BoxCollider3D(halfExtents = Vector3f(0.5f)))
        .addComponent(RigidBody3D(mass = 1f, bodyType = BodyType.Dynamic))
        .also { add(it) }

    /** A heavy kinematic ball, as a ragdoll bone is, overlapping whatever stands at [x]. */
    private fun IPhysics3D.bone(x: Float): IRigidBodyHandle =
        createRigidBody(ColliderShape.Capsule(0.3f, 0.1f, 1), 10f).also {
            it.setLocation(Vector3f(x, 0f, 0f))
            it.isKinematic = true
        }

    private fun IPhysics3D.steps(n: Int) = repeat(n) { step(1f / 60f) }

    private fun GameObject.x(): Float = requireComponent<RigidBody3D>().getWorldPosition().x

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun Part_PassesThroughItsOwnerOnly(backend: PhysicsBackend) {
        val world = create(backend)
        val owner = world.box("Owner", 0f)
        val other = world.box("Other", 10f)
        listOf(0.4f, 10.4f).forEach { world.attachPart(world.bone(it), owner) }
        world.steps(30)
        assertEquals(0f, owner.x(), 1e-3f)
        assertTrue(other.x() < 9.9f, "pushed by a part of another object: ${other.x()}")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun Part_AttachedWhileTouching_StopsPushing_AndPushesAgainOnceDetached(backend: PhysicsBackend) {
        val world = create(backend)
        val owner = world.box("Owner", 0f)
        val bone = world.bone(0.7f)
        world.steps(1)
        world.attachPart(bone, owner)
        val start = owner.x()
        val body = owner.requireComponent<RigidBody3D>()
        body.linearVelocity = Vector3f(1f, 0f, 0f)
        world.steps(30)
        assertTrue(owner.x() > start + 0.3f, "moves through its own part: $start to ${owner.x()}")
        body.linearVelocity = Vector3f()
        world.attachPart(bone, null)
        val before = owner.x()
        world.steps(30)
        assertTrue(abs(owner.x() - before) > 0.05f, "pushed again: $before to ${owner.x()}")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun Query_ExcludingTheOwner_SkipsItsParts_NotAnothers(backend: PhysicsBackend) {
        val world = create(backend)
        val owner = world.box("Owner", 0f)
        val other = world.box("Other", 10f)
        world.attachPart(world.bone(2f), owner)
        val from = Vector3f()
        val to = Vector3f(20f, 0f, 0f)
        val shape = ColliderShape.Capsule(0.1f, 1e-3f, 1)
        val body = owner.requireComponent<RigidBody3D>()

        assertSame(other, world.raycast(from, to, ALL_LAYERS, body)?.gameObject)
        assertSame(other, world.shapeCast(shape, from, to, ALL_LAYERS, body)?.gameObject)
        assertEquals(listOf(other), world.raycastAll(from, to, ALL_LAYERS, body).map { it.gameObject })
        assertEquals(9.5f / 20f, world.raycastClosest(from, to, body) ?: 0f, 0.03f)

        val fromOther = world.raycast(Vector3f(8f, 0f, 0f), from, ALL_LAYERS, other.requireComponent<RigidBody3D>())
        assertSame(owner, fromOther?.gameObject, "another object's query still meets the part")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun Query_ThatHitsAPart_ReportsItsOwner_AndThePart(backend: PhysicsBackend) {
        val world = create(backend)
        val owner = world.box("Owner", 0f)
        val part = world.bone(3f).also { world.attachPart(it, owner) }
        val loose = world.bone(6f)
        world.steps(1)
        val shape = ColliderShape.Capsule(0.1f, 1e-3f, 1)

        fun assertHits(x: Float, body: GameObject?, bone: IRigidBodyHandle?) {
            val from = Vector3f(x, 0f, 5f)
            val to = Vector3f(x, 0f, -5f)
            val hits = listOf(
                world.raycast(from, to), world.shapeCast(shape, from, to), world.raycastAll(from, to).single(),
            )
            hits.forEach {
                assertSame(body, it?.gameObject, "at $x")
                assertSame(bone, it?.part, "at $x")
            }
        }
        assertHits(3f, owner, part)
        assertHits(0f, owner, null)
        assertHits(6f, null, null)

        world.attachPart(part, null)
        assertHits(3f, null, null)
        world.attachPart(loose, owner)
        assertHits(6f, owner, loose)
    }

    /** As an animated ragdoll's bones do between two steps. */
    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun Query_MeetsAPartWhereItMovedSinceTheLastStep(backend: PhysicsBackend) {
        val world = create(backend)
        val owner = world.box("Owner", 0f)
        val part = world.bone(3f).also { world.attachPart(it, owner) }
        world.steps(2)
        val ball = ColliderShape.Capsule(0.1f, 1e-3f, 1)
        fun assertAt(x: Float, expected: GameObject?) {
            val from = Vector3f(x, 0f, 5f)
            val to = Vector3f(x, 0f, -5f)
            assertSame(expected, world.raycast(from, to)?.gameObject, "ray at $x")
            assertSame(expected, world.shapeCast(ball, from, to)?.gameObject, "sweep at $x")
            assertSame(expected, world.overlap(ball, Vector3f(x, 0f, 0f)).singleOrNull(), "overlap at $x")
        }
        for (x in listOf(5f, 7f, 7.3f)) {
            part.setLocation(Vector3f(x, 0f, 0f))
            assertAt(x, owner)
            assertAt(3f, null)
        }
        world.steps(1)
        assertAt(7.3f, owner)
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun Overlap_ListsAnOwnerOnce_AtItsNearestPart(backend: PhysicsBackend) {
        val world = create(backend)
        val owner = world.box("Owner", 0f)
        val other = world.box("Other", 5f)
        listOf(1.5f, 7f, 8f).forEach { world.attachPart(world.bone(it), owner) }
        fun around(x: Float, radius: Float) =
            world.overlap(ColliderShape.Capsule(radius, 1e-3f, 1), Vector3f(x, 0f, 0f))

        assertEquals(listOf(owner), around(7.5f, 1f), "parts only")
        assertEquals(listOf(owner, other), around(6.5f, 7f), "its part at 7 is nearer than the other box at 5")
        assertEquals(listOf(other, owner), around(4f, 4.5f), "the other box is nearer than any of its parts")
        val body = owner.requireComponent<RigidBody3D>()
        val withoutOwner = world.overlap(ColliderShape.Box(Vector3f(1f)), Vector3f(7.5f, 0f, 0f), excludeBody = body)
        assertEquals(emptyList<GameObject>(), withoutOwner)
    }

    @Test
    fun RagdollOwner_IsTheNearestCharacterOrDynamicBody_NotTheFloor() {
        fun go(name: String, vararg children: GameObject) = GameObject(name).also { children.forEach(it::addChild) }
        val mesh = go("Mesh")
        val character = go("Character", go("Model", mesh)).addComponent(CharacterBody3D())
        go("Lift", character).addComponent(RigidBody3D(bodyType = BodyType.Dynamic))
        assertSame(character, ragdollBodyOwner(mesh))
        assertSame(character, ragdollBodyOwner(character))

        val lying = go("Lying")
        go("Floor", lying).addComponent(RigidBody3D(bodyType = BodyType.Static))
        assertSame(lying, ragdollBodyOwner(lying))
    }
}
