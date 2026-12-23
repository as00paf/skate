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
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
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
        assertNotNull(fromOther)
        assertNull(fromOther?.gameObject, "another object's query still meets the part")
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
