package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.physics3d.CharacterGround
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GPL-60: gameplay's view of a player's body, rigid or character. */
class CharacterBodiesTest {

    @Test
    fun `a native character's ground state decides standing, with its normal and slope`() {
        val probed = GroundInfo(found = true, distance = 0.02f, grounded = false, walkable = true)
        val flat = CharacterBodies.nativeGround(probed, CharacterGround.ON_GROUND, Vector3f(0f, 1f, 0f))
        assertTrue(flat.standing)
        assertEquals(0.02f, flat.distance, "the probe's distance is kept (foot IK, steps)")
        assertEquals(0f, flat.slopeDeg, 1e-3f)

        val steep = CharacterBodies.nativeGround(probed, CharacterGround.ON_STEEP_GROUND, Vector3f(0f, 0.5f, 0.866f))
        assertTrue(steep.grounded)
        assertFalse(steep.walkable)
        assertFalse(steep.standing, "too steep to stand: it slides")
        assertEquals(60f, steep.slopeDeg, 0.1f)

        listOf(CharacterGround.IN_AIR, CharacterGround.NOT_SUPPORTED).forEach {
            assertFalse(CharacterBodies.nativeGround(GroundInfo(found = true, grounded = true), it, Vector3f(0f, 1f, 0f)).standing, "$it")
        }

        val unseen = CharacterBodies.nativeGround(GroundInfo(), CharacterGround.ON_GROUND, Vector3f())
        assertTrue(unseen.found && unseen.standing, "the character touches ground the rays missed")
        assertEquals(0f, unseen.distance)
        assertEquals(1f, unseen.normal.y, "a zero normal falls back to up")
    }

    @Test
    fun `the body of a player is its rigid body first, else its character body`() {
        val character = CharacterBody3D()
        val walker = GameObject("Walker").addComponent(Transform(Vector3f(1f, 2f, 3f))).addComponent(character)
        assertSame(character, CharacterBodies.of(walker))
        assertFalse(CharacterBodies.inWorld(character))
        assertFalse(CharacterBodies.isNative(character), "not in a world yet")
        assertEquals(Vector3f(1f, 2f, 3f), CharacterBodies.feet(character, footOffset = 0.9f), "a character's position is its feet")
        assertEquals(character.effectiveCollisionMask(), CharacterBodies.collisionMask(character))

        val rigid = RigidBody3D(80f).apply { collisionMask = 5 }
        val skater = GameObject("Skater").addComponent(rigid)
        assertSame(rigid, CharacterBodies.of(skater))
        assertEquals(5, CharacterBodies.collisionMask(rigid))
        assertFalse(CharacterBodies.isNative(rigid))
        assertNull(CharacterBodies.of(GameObject("Prop")))
    }

    @Test
    fun AKinematicRigidBody_ReadsAsStill_WithoutAskingTheBackend() {
        val handle = object : com.pafoid.skate.engine.physics3d.IRigidBodyHandle {
            override val mass = 70f
            override val linearDamping = 0f
            override val angularDamping = 0f
            override var friction = 0f
            override var restitution = 0f
            override var collisionLayer = 1
            override var collisionMask = -1
            override var isTrigger = false
            override var isKinematic = true
            private val v = Vector3f(1f, 2f, 3f)
            override var linearVelocity: Vector3f
                get() = if (isKinematic) throw AssertionError("not dynamic") else Vector3f(v)
                set(value) { v.set(value) }
            override var angularVelocity = Vector3f()
            override var gravityScale = 1f
            override fun setContinuousCollision(motionThreshold: Float, sweptRadius: Float) {}
            override fun setDamping(linear: Float, angular: Float) {}
            override fun setAngularFactor(factor: Vector3f) {}
            override fun applyCentralForce(force: Vector3f) {}
            override fun applyImpulse(impulse: Vector3f, relPos: Vector3f) {}
            override fun applyTorqueImpulse(torque: Vector3f) {}
            override fun applyForce(force: Vector3f, relPos: Vector3f) {}
            override fun getLocation(out: Vector3f): Vector3f = out
            override fun setLocation(location: Vector3f) {}
            override fun getRotation(out: org.joml.Quaternionf): org.joml.Quaternionf = out
            override fun setRotation(rotation: org.joml.Quaternionf) {}
        }
        val body = RigidBody3D(70f).apply { rawBody = handle }
        assertEquals(Vector3f(), CharacterBodies.velocity(body), "placed by a move: still")
        handle.isKinematic = false
        assertEquals(Vector3f(1f, 2f, 3f), CharacterBodies.velocity(body))
    }
}
