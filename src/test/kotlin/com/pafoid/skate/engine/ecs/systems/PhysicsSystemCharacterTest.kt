package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.CharacterGround
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/** PHY-19e: `PhysicsSystem` adds, steps, writes back and removes `CharacterBody3D` objects. */
class PhysicsSystemCharacterTest {
    private val worlds = ArrayList<IPhysics3D>()

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    private fun floor() = GameObject("Floor")
        .addComponent(Transform(Vector3f(0f, -0.5f, 0f)))
        .addComponent(RigidBody3D(0f, BodyType.Static))
        .addComponent(BoxCollider3D(Vector3f(20f, 0.5f, 20f)))

    private fun walker(feet: Vector3f) = GameObject("Walker")
        .addComponent(Transform(Vector3f(feet)))
        .addComponent(CharacterBody3D())

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun PhysicsSystem_Character_WalksAndWritesItsFeetToTheTransform(backend: PhysicsBackend) {
        val world = PhysicsBackends.create(backend).also { worlds += it }
        val physics = PhysicsSystem(mockk(relaxed = true), null, world)
        val manager = SystemManager().apply { addSystem(physics); addSystem(PhysicsFrameSystem(physics)); start() }
        val walker = walker(Vector3f(0f, 0.5f, 0f))
        val scene = Scene().apply {
            addComponent(ScenePhysicsComponent())
            addChild(floor())
            addChild(walker)
        }
        manager.loadScene(scene)
        val body = walker.getComponent<CharacterBody3D>()!!
        assertNotNull(body.rawCharacter, "added on load")
        val bodiesWithCharacter = world.rigidBodyCount

        scene.isRunning = true
        repeat(60) { manager.update(1f / 60f) }
        repeat(30) {
            body.linearVelocity = Vector3f(2f, body.linearVelocity.y, 0f)
            manager.update(1f / 60f)
        }

        val t = walker.getComponent<Transform>()!!.translation
        assertEquals(CharacterGround.ON_GROUND, body.groundState)
        assertEquals(0f, t.y, 0.05f, "landed on its feet: $t")
        assertTrue(t.x > 0.5f, "walked: $t")

        scene.removeChild(walker)
        manager.update(1f / 60f)
        assertNull(body.rawCharacter, "removed with its object")
        assertEquals(bodiesWithCharacter - 1, world.rigidBodyCount)
    }
}
