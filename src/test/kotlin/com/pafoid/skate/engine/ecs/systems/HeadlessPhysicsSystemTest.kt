package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/** A headless session (CLI, MCP) builds a physics world with no debug renderer and no GL context. */
class HeadlessPhysicsSystemTest {

    private var world: IPhysics3D? = null

    @AfterEach
    fun tearDown() {
        world?.destroy()
    }

    private fun box(name: String, center: Vector3f, half: Vector3f) = GameObject(name)
        .addComponent(Transform(center))
        .addComponent(RigidBody3D(0f, BodyType.Static))
        .addComponent(BoxCollider3D(half))

    @Test
    fun AHeadlessPhysicsSystem_BuildsTheSceneWorld_AndAnswersQueries() {
        NativeLibraryLoader().loadNativeLibrary()
        val system = PhysicsSystem(debugRenderer = null)
        val manager = SystemManager().apply {
            addSystem(TransformSystem())
            addSystem(system)
            addSystem(PhysicsFrameSystem(system))
            start()
        }
        val floor = box("Floor", Vector3f(0f, -0.5f, 0f), Vector3f(10f, 0.5f, 10f))
        val crate = box("Crate", Vector3f(4f, 1f, 0f), Vector3f(1f, 1f, 1f))
        val scene = Scene().apply {
            addComponent(ScenePhysicsComponent(debugEnabled = true))
            addChild(floor)
            addChild(crate)
        }
        manager.loadScene(scene)
        // Edit mode, as in a navigation bake; the scene asks for debug drawing, which has nothing to draw with
        manager.update(1f / 60f)

        val down = system.queries.raycast(Vector3f(0f, 5f, 0f), Vector3f(0f, -5f, 0f))
        assertNotNull(down)
        assertEquals(floor, down!!.gameObject)
        assertEquals(0f, down.point.y, 1e-3f)

        val ontoCrate = system.queries.raycast(Vector3f(4f, 5f, 0f), Vector3f(4f, -5f, 0f))
        assertEquals(crate, ontoCrate?.gameObject)

        val touching = system.queries.overlap(ColliderShape.Box(Vector3f(0.5f, 0.5f, 0.5f)), Vector3f(4f, 1f, 0f))
        assertTrue(crate in touching, "overlap found $touching")
        assertTrue(system.queries.overlap(ColliderShape.Box(Vector3f(0.5f)), Vector3f(0f, 20f, 0f)).isEmpty())
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun AWorldWithoutADebugRenderer_KeepsDebugDrawingOff(backend: PhysicsBackend) {
        if (backend == PhysicsBackend.BULLET) NativeLibraryLoader().loadNativeLibrary()
        val created = Physics3DFactory.create(null, backend) { error("$backend unavailable: ${it.reason}") }
            .also { world = it }

        created.debugEnabled = true
        assertFalse(created.debugEnabled)
        created.debugDraw(1f / 60f)
        assertNull(created.raycastClosest(Vector3f(0f, 5f, 0f), Vector3f(0f, 4f, 0f), null))
    }

    @Test
    fun AWorldWithADebugRenderer_StillTurnsDebugDrawingOn() {
        val created = PhysicsBackends.create(PhysicsBackend.BULLET).also { world = it }
        created.debugEnabled = true
        assertTrue(created.debugEnabled)
    }
}
