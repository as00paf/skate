package com.pafoid.skate.engine.ecs.prefab

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.removeComponent
import com.pafoid.skate.engine.requireComponent
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class PrefabRebuildPhysicsTest {
    private val service = PrefabService(Serializer())
    private val worlds = ArrayList<IPhysics3D>()

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    private fun part(name: String, x: Float) = GameObject(name)
        .addComponent(Transform(Vector3f(x, 0f, 0f)))
        .addComponent(RigidBody3D(0f).apply { bodyType = BodyType.Static })
        .addComponent(BoxCollider3D(Vector3f(0.5f)))

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun RebuiltInstance_HasOneBodyPerObject_AndNoneOnceItLosesIt(backend: PhysicsBackend) {
        val asset = service.createAsset("crate", part("Crate", 0f).also { it.addChild(part("Lid", 5f)) })
        val instance = service.instantiate(asset)
        val physics = PhysicsSystem(mockk(relaxed = true), null, PhysicsBackends.create(backend).also { worlds += it })
        SystemManager().apply { addSystem(physics); start() }.loadScene(Scene("Level").also { it.addChild(instance) })
        physics.syncEditedTransforms()
        assertEquals(2, physics.worldBodyCount)

        service.update(instance, asset)
        physics.syncEditedTransforms()
        assertEquals(2, physics.worldBodyCount, "the old bodies are gone")

        val lid = instance.children.single()
        lid.removeComponent(lid.requireComponent<RigidBody3D>())
        physics.syncEditedTransforms()
        assertEquals(1, physics.worldBodyCount, "a removed RigidBody3D takes its body along")
    }
}
