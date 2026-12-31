package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.ClimbableComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class CameraObstaclesTest {
    private val worlds = mutableListOf<IPhysics3D>()

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    private fun box(z: Float, half: Vector3f, climb: ClimbKind? = null) = GameObject("Box $z")
        .addComponent(Transform(Vector3f(0f, 0f, z), half))
        .addComponent(RigidBody3D(0f, BodyType.Static))
        .addComponent(BoxCollider3D(Vector3f(1f)))
        .also { go -> climb?.let { go.addComponent(ClimbableComponent(it)) } }

    private fun obstacles(backend: PhysicsBackend, vararg boxes: GameObject): CameraObstacles {
        val physics = PhysicsSystem(mockk(relaxed = true), null, PhysicsBackends.create(backend).also { worlds += it })
        val scene = Scene().addComponent(ScenePhysicsComponent()) as Scene
        boxes.forEach(scene::addChild)
        SystemManager().apply { addSystem(physics); start() }.loadScene(scene)
        physics.syncEditedTransforms()
        return CameraObstacles(physics.queries)
    }

    private fun CameraObstacles.reach(monkeyBarsToo: Boolean = false): Float? {
        val to = Vector3f(0f, 0f, 10f)
        val hit = if (monkeyBarsToo) cast(Vector3f(), to, RADIUS, null) else arm(Vector3f(), to, RADIUS, null)
        return hit?.let { it * 10f }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun ARailInFrontOfAWall_TheArmReachesTheWall(backend: PhysicsBackend) {
        val rail = box(4f, Vector3f(3f, 0.04f, 0.04f))
        assertEquals(6f - 0.1f - RADIUS, obstacles(backend, rail, box(6f, WALL)).reach() ?: Float.NaN, 0.06f)
        assertNull(obstacles(backend, rail).reach())
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun MonkeyBars_NeverPullTheArmIn_ButAreThereToDuckUnder(backend: PhysicsBackend) {
        val obstacles = obstacles(backend, box(4f, Vector3f(0.4f, 0.04f, 1f), ClimbKind.BARS))
        assertNull(obstacles.reach())
        assertEquals(3f - RADIUS, obstacles.reach(monkeyBarsToo = true) ?: Float.NaN, 0.06f)
    }

    private companion object {
        const val RADIUS = 0.25f
        val WALL = Vector3f(3f, 3f, 0.1f)
    }
}
