package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.physics3d.SolverIterations
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.JointComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.bullet.BulletRigidBodyHandle
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.physics3d.simple.SimplePhysics3D
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * PHY-40: the engine's physics world follows the project's backend and solver iterations, which the editor and the
 * exported game set on [Physics3DFactory] when the project opens or a setting changes.
 */
class PhysicsSystemProjectSettingsTest {

    private lateinit var physics: PhysicsSystem
    private lateinit var manager: SystemManager

    @BeforeEach
    fun setUp() {
        NativeLibraryLoader().loadNativeLibrary()
        physics = PhysicsSystem(mockk<DebugRenderer>(relaxed = true))
        manager = SystemManager()
        manager.addSystem(physics)
        manager.start()
    }

    @AfterEach
    fun tearDown() {
        Physics3DFactory.defaultBackend = PhysicsBackend.BULLET
        Physics3DFactory.solverIterations = SolverIterations.DEFAULT
        Physics3DFactory.collisionLayers = CollisionLayerTable()
    }

    private fun body(name: String, y: Float, mass: Float = 1f) = GameObject(name).apply {
        addComponent(Transform().apply { translation.set(0f, y, 0f) })
        addComponent(RigidBody3D(mass).apply { if (mass == 0f) bodyType = BodyType.Static })
        addComponent(BoxCollider3D(Vector3f(0.5f)))
    }

    private fun scene(): Scene = Scene().apply {
        name = "Main"
        addComponent(ScenePhysicsComponent())
        addChild(body("Floor", -0.5f, mass = 0f))
        addChild(body("Crate", 2f))
    }

    private fun Scene.rawBody(name: String): IRigidBodyHandle? = children.first { it.name == name }.getComponent<RigidBody3D>()?.rawBody

    @Test
    fun sceneLoad_RebuildsTheWorldOnANewProjectBackend() {
        val scene = scene()
        manager.loadScene(scene)
        assertEquals(PhysicsBackend.BULLET, physics.backend)
        assertTrue(scene.rawBody("Crate") is BulletRigidBodyHandle)

        Physics3DFactory.defaultBackend = PhysicsBackend.SIMPLE
        val reloaded = scene()
        manager.loadScene(reloaded)

        assertEquals(PhysicsBackend.SIMPLE, physics.backend)
        assertEquals(2, physics.worldBodyCount)
        assertNotNull(reloaded.rawBody("Crate"))
        assertFalse(reloaded.rawBody("Crate") is BulletRigidBodyHandle)
    }

    @Test
    fun editModeFrame_SwapsTheBackendAndReAddsEveryBody() {
        val scene = scene()
        manager.loadScene(scene)

        Physics3DFactory.defaultBackend = PhysicsBackend.SIMPLE
        physics.onFrame(0f, 0f)

        assertEquals(PhysicsBackend.SIMPLE, physics.backend)
        assertEquals(2, physics.worldBodyCount)
        assertFalse(scene.rawBody("Crate") is BulletRigidBodyHandle)
    }

    @Test
    fun playKeepsItsWorld_TheSwapWaitsForEditMode() {
        val scene = scene()
        manager.loadScene(scene)
        scene.isRunning = true
        manager.update(1f / 30f)

        Physics3DFactory.defaultBackend = PhysicsBackend.SIMPLE
        physics.onFrame(0f, 0f)
        manager.update(1f / 30f)
        assertEquals(PhysicsBackend.BULLET, physics.backend)
        assertTrue(scene.rawBody("Crate") is BulletRigidBodyHandle)

        scene.isRunning = false
        physics.onFrame(0f, 0f)
        assertEquals(PhysicsBackend.SIMPLE, physics.backend)
    }

    @Test
    fun simulationRunsOnTheNewWorld() {
        val scene = scene()
        manager.loadScene(scene)
        Physics3DFactory.defaultBackend = PhysicsBackend.SIMPLE
        physics.onFrame(0f, 0f)

        scene.isRunning = true
        repeat(30) { manager.update(1f / 30f) }

        val crate = scene.children.first { it.name == "Crate" }.getComponent<RigidBody3D>()!!.rawBody!!
        val y = crate.getLocation(Vector3f()).y
        assertTrue(y < 2f, "the crate falls in the Simple world (y=$y)")
    }

    @Test
    fun jointsAreRebuiltInTheNewWorld() {
        val scene = scene().apply {
            val anchor = children.first { it.name == "Floor" }
            children.first { it.name == "Crate" }.addComponent(JointComponent(connectedBodyGuid = anchor.guid))
        }
        val joint = scene.children.first { it.name == "Crate" }.getComponent<JointComponent>()!!
        manager.loadScene(scene)
        scene.isRunning = true
        manager.update(1f / 30f)
        val bulletConstraint = joint.constraint
        assertNotNull(bulletConstraint)

        scene.isRunning = false
        Physics3DFactory.defaultBackend = PhysicsBackend.JOLT
        physics.onFrame(0f, 0f)
        assertEquals(PhysicsBackend.JOLT, physics.backend)
        assertNull(joint.constraint, "the Bullet constraint is released with its world")

        scene.isRunning = true
        manager.update(1f / 30f)
        assertNotNull(joint.constraint)
        assertTrue(joint.constraint !== bulletConstraint)
    }

    @Test
    fun anInjectedWorldIsNeverReplaced() {
        val world = SimplePhysics3D()
        val injected = PhysicsSystem(mockk(relaxed = true), physics3d = world)
        val local = SystemManager().apply { addSystem(injected); start() }
        Physics3DFactory.defaultBackend = PhysicsBackend.JOLT
        local.loadScene(scene())
        injected.onFrame(0f, 0f)

        assertNull(injected.backend)
        assertEquals(2, world.rigidBodyCount)
    }

    @Test
    fun solverIterations_FollowTheFactoryEveryFrame() {
        manager.loadScene(scene())
        assertEquals(SolverIterations.DEFAULT, physics.solverIterations)

        Physics3DFactory.solverIterations = 25
        physics.onFrame(0f, 0f)
        assertEquals(25, physics.solverIterations)

        // Also while playing: the solver count is safe to change between steps
        scene().also { manager.loadScene(it); it.isRunning = true }
        Physics3DFactory.solverIterations = 4
        physics.onFrame(0f, 0f)
        assertEquals(4, physics.solverIterations)
    }

    @Test
    fun solverIterations_CarryOverToARebuiltWorld() {
        manager.loadScene(scene())
        Physics3DFactory.solverIterations = 40
        Physics3DFactory.defaultBackend = PhysicsBackend.JOLT
        physics.onFrame(0f, 0f)

        assertEquals(PhysicsBackend.JOLT, physics.backend)
        assertEquals(40, physics.solverIterations)
    }

    @Test
    fun collisionLayers_ANewTableReachesEveryBodyOnTheNextFrame() {
        // PHY-30: Project Settings replaces the table while the scene is loaded
        val scene = scene()
        scene.children.first { it.name == "Crate" }.getComponent<RigidBody3D>()!!.collisionLayer = 0b10
        manager.loadScene(scene)
        assertEquals(ALL_LAYERS, scene.rawBody("Crate")!!.collisionMask)

        Physics3DFactory.collisionLayers = CollisionLayerTable().withPair(0, 1, false)
        physics.onFrame(0f, 0f)

        assertEquals(ALL_LAYERS and 0b1.inv(), scene.rawBody("Crate")!!.collisionMask)
        assertEquals(ALL_LAYERS and 0b10.inv(), scene.rawBody("Floor")!!.collisionMask)
    }

    @Test
    fun collisionLayers_BodiesAddedAfterwardUseTheTable() {
        Physics3DFactory.collisionLayers = CollisionLayerTable().withPair(0, 1, false)
        val scene = scene()
        manager.loadScene(scene)

        assertEquals(ALL_LAYERS and 0b10.inv(), scene.rawBody("Floor")!!.collisionMask)
    }
}
