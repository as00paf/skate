package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.JointComponent
import com.pafoid.skate.engine.ecs.components.JointType
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.requireComponent
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

class PhysicsSystemSecondPlayTest {
    private val manager = SystemManager()

    @AfterEach
    fun cleanup() {
        Physics3DFactory.defaultBackend = PhysicsBackend.BULLET
    }

    private fun box(name: String, at: Vector3f, half: Vector3f = Vector3f(0.25f), mass: Float = 1f) = GameObject(name)
        .addComponent(Transform(Vector3f(at)))
        .addComponent(RigidBody3D(mass, if (mass == 0f) BodyType.Static else BodyType.Dynamic))
        .addComponent(BoxCollider3D(half))

    private fun lateCrate() = box("Late", Vector3f(-1f, 0.3f, 0.1f))

    private fun scene(): Scene = Scene().apply {
        addComponent(ScenePhysicsComponent(gravity = Vector3f(0f, -12f, 0f)))
        addChild(box("Floor", Vector3f(0f, -0.5f, 0f), Vector3f(20f, 0.5f, 20f), mass = 0f))
        for (i in 0 until 25) addChild(box("Brick$i", Vector3f(i % 5 * 0.52f, 0.25f + i / 5 * 0.5f, 0f)))
        addChild(box("Ball", Vector3f(1f, 1f, 6f), mass = 20f))
        var above = ""
        for (i in 0 until 4) {
            val link = box("Link$i", Vector3f(0.6f * i, 5f, 1f), Vector3f(0.2f))
            val end = if (i == 0) Vector3f() else Vector3f(0.3f, 0f, 0f)
            val joint = JointComponent(JointType.CONE_TWIST, above, Vector3f(-0.3f, 0f, 0f), end)
            addChild(link.addComponent(joint))
            above = link.guid
        }
        for (i in 0 until 6) {
            val walker = GameObject("Walker$i").addComponent(Transform(Vector3f(i * 0.9f - 1f, 0f, -3f)))
            addChild(walker.addComponent(CharacterBody3D()))
        }
    }

    private fun play(scene: Scene): List<String> {
        scene.isRunning = true
        val steps = (0 until STEPS).map { step ->
            if (step == 5) scene.named("Ball").requireComponent<RigidBody3D>().linearVelocity = Vector3f(0f, 1f, -14f)
            walkers(scene).forEach { it.linearVelocity = Vector3f(0f, it.linearVelocity.y, 2f) }
            manager.update(DT)
            positions(scene)
        }
        scene.isRunning = false
        return steps
    }

    private fun Scene.named(name: String) = children.first { it.name == name }

    private fun walkers(scene: Scene) = scene.children.mapNotNull { it.getComponent<CharacterBody3D>() }

    private fun positions(scene: Scene): String = scene.children.sortedBy { it.name }.joinToString("\n") { go ->
        val at = Vector3f()
        val turn = Quaternionf()
        go.getComponent<RigidBody3D>()?.rawBody?.let {
            it.getLocation(at)
            it.getRotation(turn)
        }
        go.getComponent<CharacterBody3D>()?.rawCharacter?.getPosition(at)
        "${go.name} ${at.x} ${at.y} ${at.z} ${turn.x} ${turn.y} ${turn.z} ${turn.w}"
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun SecondPlay_OfAnEditedScene_RepeatsEveryStep(backend: PhysicsBackend) {
        NativeLibraryLoader().loadNativeLibrary()
        Physics3DFactory.defaultBackend = backend
        val physics = PhysicsSystem(null)
        manager.addSystem(physics)
        manager.addSystem(PhysicsFrameSystem(physics))
        manager.start()

        val edited = scene()
        manager.loadScene(edited)
        manager.update(0.01f)
        edited.addChild(lateCrate(), 0)
        edited.requireComponent<ScenePhysicsComponent>().gravity.set(0f, -9f, 0f)
        manager.update(0.01f)
        val first = play(edited)

        val restored = scene().apply {
            addChild(lateCrate(), 0)
            requireComponent<ScenePhysicsComponent>().gravity.set(0f, -9f, 0f)
        }
        manager.loadScene(restored)
        manager.update(0.01f)
        val second = play(restored)

        assertEquals(backend, physics.backend)
        val step = first.indices.firstOrNull { first[it] != second[it] }
        assertEquals(null, step, "the first step that differs")
    }

    private companion object {
        const val DT = 1f / 60f
        const val STEPS = 240
    }
}
