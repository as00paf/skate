package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.physics3d.CharacterScenes.box
import com.pafoid.skate.engine.physics3d.CharacterScenes.character
import com.pafoid.skate.engine.physics3d.CharacterScenes.characterObject
import com.pafoid.skate.engine.physics3d.CharacterScenes.feet
import com.pafoid.skate.engine.physics3d.CharacterScenes.ground
import com.pafoid.skate.engine.physics3d.CharacterScenes.walk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-19e §5.6: on Bullet a `CharacterBody3D` is a dynamic capsule that does not rotate ([RigidBodyCharacter]). */
class RigidBodyCharacterTest {

    private val world = PhysicsBackends.create(PhysicsBackend.BULLET)

    @AfterEach
    fun tearDown() = world.destroy()

    @Test
    fun Bullet_HasNoNativeCharacter_UsesTheCapsule() {
        val go = characterObject(Vector3f(0f, 0f, 0f))
        assertNull(world.createCharacter(CharacterDescription.of(go)!!, go))
        assertTrue(world.character(go) is RigidBodyCharacter)
    }

    @Test
    fun RigidBodyCharacter_TorqueImpulse_DoesNotRotateIt() {
        world.ground()
        val ch = world.character(characterObject(Vector3f(0f, 0f, 0f))) as RigidBodyCharacter
        ch.capsule.applyTorqueImpulse(Vector3f(5f, 5f, 5f))
        world.walk(ch, 0f, 0f, 30)

        assertTrue(ch.capsule.angularVelocity.length() < 1e-3f, "angular factor 0: ${ch.capsule.angularVelocity}")
        assertTrue(ch.getRotation(Quaternionf()).equals(Quaternionf(), 1e-4f))
    }

    @Test
    fun RigidBodyCharacter_LinearVelocity_RoundTrips() {
        val ch = world.character(characterObject(Vector3f(0f, 5f, 0f)))
        ch.linearVelocity = Vector3f(1f, 2f, -3f)

        assertTrue(ch.linearVelocity.equals(Vector3f(1f, 2f, -3f), 1e-5f), "${ch.linearVelocity}")
    }

    @Test
    fun RigidBodyCharacter_OnGround_StandsOnItsFeet() {
        world.ground()
        val ch = world.character(characterObject(Vector3f(0f, 0.02f, 0f)))
        world.walk(ch, 0f, 0f, 60)

        assertEquals(CharacterGround.ON_GROUND, ch.groundState)
        assertEquals(0f, ch.feet().y, 0.05f)
    }

    @Test
    fun RigidBodyCharacter_Falling_IsInAir() {
        world.ground()
        val ch = world.character(characterObject(Vector3f(0f, 5f, 0f)))
        world.walk(ch, 0f, 0f, 5)

        assertEquals(CharacterGround.IN_AIR, ch.groundState)
    }

    @Test
    fun RigidBodyCharacter_UnderCeiling_CannotStandUp() {
        world.ground()
        world.box(Vector3f(0f, 1.5f, 0f), Vector3f(2f, 0.5f, 2f), name = "Ceiling")
        val ch = world.character(characterObject(Vector3f(6f, 0f, 0f), CharacterBody3D(crouchHeight = 0.2f)))
        assertTrue(ch.setCrouching(true))
        ch.setPose(Vector3f(0f, 0f, 0f), Quaternionf(), clearMotion = true)
        world.walk(ch, 0f, 0f, 10)

        assertFalse(ch.setCrouching(false))
        assertTrue(ch.crouching)
        assertEquals(0f, ch.feet().y, 0.05f)

        ch.setPose(Vector3f(6f, 0f, 0f), Quaternionf(), clearMotion = true)
        assertTrue(ch.setCrouching(false))
    }

    @Test
    fun RigidBodyCharacter_Capsule_IsHitByRaysAsTheOwner() {
        val go = characterObject(Vector3f(0f, 0f, 0f))
        world.character(go)

        val hit = world.raycast(Vector3f(5f, 1f, 0f), Vector3f(-5f, 1f, 0f), ALL_LAYERS, null)
        assertSame(go, hit?.gameObject)
    }

    @Test
    fun SimpleBackend_Character_IsACapsuleThatFalls() {
        val simple = PhysicsBackends.create(PhysicsBackend.SIMPLE)
        try {
            val go = characterObject(Vector3f(0f, 5f, 0f))
            val ch = simple.character(go)
            ch.linearVelocity = Vector3f(1f, 0f, 0f)
            simple.walk(ch, 1f, 0f, 30)

            assertTrue(ch is RigidBodyCharacter)
            assertTrue(ch.feet().y < 5f && ch.feet().x > 0.3f, "${ch.feet()}")
        } finally {
            simple.destroy()
        }
    }
}
