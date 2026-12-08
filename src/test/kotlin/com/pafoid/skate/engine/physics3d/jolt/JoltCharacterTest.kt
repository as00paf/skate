package com.pafoid.skate.engine.physics3d.jolt

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.CharacterGround
import com.pafoid.skate.engine.physics3d.CharacterScenes.DT
import com.pafoid.skate.engine.physics3d.CharacterScenes.box
import com.pafoid.skate.engine.physics3d.CharacterScenes.character
import com.pafoid.skate.engine.physics3d.CharacterScenes.characterObject
import com.pafoid.skate.engine.physics3d.CharacterScenes.feet
import com.pafoid.skate.engine.physics3d.CharacterScenes.ground
import com.pafoid.skate.engine.physics3d.CharacterScenes.walk
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.physics3d.PhysicsContactListener
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-19e §5.6: `CharacterBody3D` on Jolt is a `CharacterVirtual` with an inner body. */
class JoltCharacterTest {

    private val world = PhysicsBackends.create(PhysicsBackend.JOLT) as JoltPhysics3D

    @AfterEach
    fun tearDown() = world.destroy()

    @Test
    fun JoltCharacter_OnFlatGround_StaysOnGround() {
        world.ground()
        val ch = world.character(characterObject(Vector3f(0f, 0.02f, 0f)))
        world.walk(ch, 0f, 0f, 60)

        assertTrue(ch is JoltCharacter)
        assertEquals(CharacterGround.ON_GROUND, ch.groundState)
        assertEquals(0f, ch.feet().y, 0.03f)
        assertTrue(ch.groundNormal(Vector3f()).y > 0.99f)
    }

    @Test
    fun JoltCharacter_StepOfThirtyCentimetres_IsClimbed() {
        world.ground()
        world.box(Vector3f(3f, 0.15f, 0f), Vector3f(1.5f, 0.15f, 2f), name = "Step")
        val ch = world.character(characterObject(Vector3f(0f, 0f, 0f)))
        world.walk(ch, 2f, 0f, 90)

        assertTrue(ch.feet().x > 2f, "walked onto the step: ${ch.feet()}")
        assertEquals(0.3f, ch.feet().y, 0.05f)
        assertEquals(CharacterGround.ON_GROUND, ch.groundState)
    }

    @Test
    fun JoltCharacter_WallOfFiftyCentimetres_BlocksIt() {
        world.ground()
        world.box(Vector3f(3f, 0.25f, 0f), Vector3f(1.5f, 0.25f, 2f), name = "Wall")
        val ch = world.character(characterObject(Vector3f(0f, 0f, 0f)))
        world.walk(ch, 2f, 0f, 90)

        assertTrue(ch.feet().x < 1.5f - 0.3f + 0.05f, "stopped at the wall: ${ch.feet()}")
        assertTrue(ch.feet().y < 0.1f, "did not climb: ${ch.feet()}")
    }

    @Test
    fun JoltCharacter_SixtyDegreeSlope_IsSteepGround() {
        // Max slope 50 degrees (the default)
        world.box(Vector3f(), Vector3f(5f, 0.5f, 2f), rotationZ = 60f, name = "Slope")
        val ch = world.character(characterObject(Vector3f(0f, 1.5f, 0f)))
        val seen = HashSet<CharacterGround>()
        world.walk(ch, 0f, 0f, 60) { seen += ch.groundState }

        assertTrue(CharacterGround.ON_STEEP_GROUND in seen, "states seen: $seen")
        assertFalse(CharacterGround.ON_GROUND in seen, "states seen: $seen")
    }

    @Test
    fun JoltCharacter_UnderOneMetreCeiling_StaysCrouched() {
        world.ground()
        world.box(Vector3f(0f, 1.5f, 0f), Vector3f(2f, 0.5f, 2f), name = "Ceiling")
        // Crouched it is 0.2 + 2 * 0.3 = 0.8 m tall, standing 1.8 m
        val ch = world.character(characterObject(Vector3f(6f, 0f, 0f), CharacterBody3D(crouchHeight = 0.2f)))
        world.walk(ch, 0f, 0f, 10)
        assertTrue(ch.setCrouching(true))
        ch.setPose(Vector3f(0f, 0f, 0f), Quaternionf(), clearMotion = true)
        world.walk(ch, 0f, 0f, 10)

        assertFalse(ch.setCrouching(false), "stood up under the ceiling")
        assertTrue(ch.crouching)

        ch.setPose(Vector3f(6f, 0f, 0f), Quaternionf(), clearMotion = true)
        world.walk(ch, 0f, 0f, 2)
        assertTrue(ch.setCrouching(false), "stands up in the open")
        assertFalse(ch.crouching)
    }

    @Test
    fun JoltCharacter_InnerBody_IsHitByRaysAsTheOwner() {
        world.ground()
        val go = characterObject(Vector3f(0f, 0f, 0f))
        val ch = world.character(go)
        world.walk(ch, 0f, 0f, 2)

        val hit = world.raycast(Vector3f(5f, 1f, 0f), Vector3f(-5f, 1f, 0f), ALL_LAYERS, null)
        assertNotNull(hit)
        assertSame(go, hit!!.gameObject)
        assertEquals(0.3f, hit.point.x, 0.05f)
        // Excluding the character's body skips it (gameplay probes exclude their own character)
        val past = world.raycast(Vector3f(5f, 1f, 0f), Vector3f(-5f, 1f, 0f), ALL_LAYERS, go.getComponent<CharacterBody3D>())
        assertTrue(past == null || past.gameObject !== go)
    }

    @Test
    fun JoltCharacter_WalkingThroughTrigger_EntersThenExits() {
        val events = mutableListOf<String>()
        world.contactListener = object : PhysicsContactListener {
            override fun onCollisionStarted(a: GameObject, b: GameObject, point: Vector3f, normal: Vector3f, impulse: Float) {}
            override fun onTriggerEnter(trigger: GameObject, other: GameObject) { events += "enter ${trigger.name} ${other.name}" }
            override fun onTriggerExit(trigger: GameObject, other: GameObject) { events += "exit ${trigger.name} ${other.name}" }
        }
        world.ground()
        world.box(Vector3f(2f, 1f, 0f), Vector3f(0.5f, 1f, 2f), trigger = true, name = "Zone")
        val ch = world.character(characterObject(Vector3f(0f, 0f, 0f)))
        world.walk(ch, 3f, 0f, 120)

        assertTrue(ch.feet().x > 4f, "walked through the trigger, not into it: ${ch.feet()}")
        assertEquals(listOf("enter Zone Character", "exit Zone Character"), events)
    }

    @Test
    fun JoltCharacter_WalkingIntoTenKilogramBox_PushesIt() {
        world.ground()
        val crate = world.box(Vector3f(1.5f, 0.5f, 0f), Vector3f(0.5f), mass = 10f, name = "Crate")
        val ch = world.character(characterObject(Vector3f(0f, 0f, 0f)))
        world.walk(ch, 2f, 0f, 90)

        val x = crate.getComponent<RigidBody3D>()!!.rawBody!!.getLocation(Vector3f()).x
        assertTrue(x > 1.8f, "the crate moved: x=$x")
    }

    @Test
    fun JoltCharacter_Removed_LeavesNoBodyAndFreesItsObjects() {
        world.ground()
        val bodies = world.rigidBodyCount
        val ch = world.character(characterObject(Vector3f(0f, 0f, 0f))) as JoltCharacter
        assertEquals(bodies + 1, world.rigidBodyCount, "the inner body is in the world")
        world.walk(ch, 1f, 0f, 5)
        val owned = ch.ownedNativeObjects

        world.removeCharacter(ch)
        world.step(DT)

        assertEquals(bodies, world.rigidBodyCount)
        assertTrue(owned.none { it.hasAssignedNativeObject() })
        assertTrue(world.raycast(Vector3f(5f, 1f, 0f), Vector3f(-5f, 1f, 0f), ALL_LAYERS, null) == null)
    }
}
