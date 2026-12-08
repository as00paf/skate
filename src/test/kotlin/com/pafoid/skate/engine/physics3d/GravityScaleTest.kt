package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.CharacterScenes.DT
import com.pafoid.skate.engine.physics3d.CharacterScenes.box
import com.pafoid.skate.engine.physics3d.CharacterScenes.character
import com.pafoid.skate.engine.physics3d.CharacterScenes.characterObject
import com.pafoid.skate.engine.physics3d.CharacterScenes.walk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

/** PHY-60 (GPL-29 slice p1): per-body gravity scale on every backend, for rigid bodies and characters. */
class GravityScaleTest {
    private val worlds = ArrayList<IPhysics3D>()

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    private fun world(backend: PhysicsBackend) = PhysicsBackends.create(backend).also { worlds += it }

    private fun IPhysics3D.crate(x: Float, scale: Float): RigidBody3D {
        val go = GameObject("Crate").apply {
            addComponent(Transform(Vector3f(x, 10f, 0f)))
            addComponent(RigidBody3D(1f).also { it.gravityScale = scale })
            addComponent(com.pafoid.skate.engine.ecs.components.BoxCollider3D(Vector3f(0.5f)))
        }
        add(go)
        return go.getComponent<RigidBody3D>()!!
    }

    private fun RigidBody3D.y() = rawBody!!.getLocation(Vector3f()).y
    private fun RigidBody3D.vy() = rawBody!!.linearVelocity.y

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun AtZero_ABodyHoldsItsHeight_AtOneItFalls_AndChangesApplyAtRuntime(backend: PhysicsBackend) {
        val world = world(backend)
        val held = world.crate(-5f, 0f)
        val falling = world.crate(5f, 1f)

        repeat(60) { world.step(DT) }
        assertEquals(10f, held.y(), 1e-3f, "scale 0: no gravity")
        assertEquals(10f - 0.5f * 9.81f, falling.y(), 0.3f, "scale 1: falls as before")
        assertEquals(0f, held.rawBody!!.gravityScale, "a new body takes the component's scale")

        // At runtime: the held one starts falling, the falling one coasts at the speed it had
        held.gravityScale = 1f
        falling.gravityScale = 0f
        val coast = falling.vy()
        repeat(30) { world.step(DT) }
        assertTrue(held.y() < 10f - 1f, "released: ${held.y()}")
        assertEquals(coast, falling.vy(), 0.05f, "no more gravity: its speed stays")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun AScaledBody_FollowsAWorldGravityChange(backend: PhysicsBackend) {
        val world = world(backend)
        val half = world.crate(0f, 0.5f)
        world.setGravity(Vector3f(0f, -20f, 0f))
        repeat(60) { world.step(DT) }
        assertEquals(-10f, half.vy(), 0.3f, "half of the new gravity for a second")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun ACharacterAtZero_HangsInTheAir_UntilItsScaleGoesBackToOne(backend: PhysicsBackend) {
        val world = world(backend)
        world.box(Vector3f(0f, -0.5f, 0f), Vector3f(20f, 0.5f, 20f), name = "Ground")
        val go = characterObject(Vector3f(0f, 5f, 0f), CharacterBody3D().apply { gravityScale = 0f })
        val character = world.character(go)
        val body = go.getComponent<CharacterBody3D>()!!
        assertEquals(0f, character.gravityScale, "a new backend character takes the component's scale")

        world.walk(character, 0f, 0f, 60)
        assertEquals(5f, character.getPosition(Vector3f()).y, 0.02f, "no gravity")

        body.gravityScale = 1f
        world.walk(character, 0f, 0f, 30)
        assertTrue(character.getPosition(Vector3f()).y < 4.5f, "falls again: ${character.getPosition(Vector3f()).y}")
    }

    @Test
    fun GravityScale_IsSaved() {
        val serializer = Serializer()
        val scene = Scene().apply {
            addChild(GameObject("Crate").apply { addComponent(Transform()); addComponent(RigidBody3D().also { it.gravityScale = 0.25f }) })
            addChild(GameObject("Walker").apply { addComponent(Transform()); addComponent(CharacterBody3D().also { it.gravityScale = 0f }) })
        }
        val loaded = serializer.decodeFile<Scene>(FileKind.SCENE, serializer.encodeFile(FileKind.SCENE, scene))
        assertEquals(0.25f, loaded.children.single { it.name == "Crate" }.getComponent<RigidBody3D>()!!.gravityScale)
        assertEquals(0f, loaded.children.single { it.name == "Walker" }.getComponent<CharacterBody3D>()!!.gravityScale)
    }
}
