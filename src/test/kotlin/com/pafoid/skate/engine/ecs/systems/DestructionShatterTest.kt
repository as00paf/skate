package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.FractureSource
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.Fractured
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import com.pafoid.skate.engine.physics3d.destruction.FracturePiece
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/** PHY-29c: a SHATTER prop breaks into its `.skfracture` pieces, or is removed when it can't. */
class DestructionShatterTest {
    private val events = EventSystem()
    private val scene = Scene()
    private val manager = SystemManager()
    private val worlds = ArrayList<IPhysics3D>()
    private val fractured = mutableListOf<Fractured>()
    private val warnings = mutableListOf<String>()
    private val debris = DebrisSystem()
    private lateinit var destruction: DestructionSystem

    /** Two pieces side by side along X, the left one anchored when [anchored]. */
    private fun data(anchored: Boolean = false) = FractureData(
        model = "",
        pieces = listOf(-0.25f, 0.25f).mapIndexed { i, x ->
            val hull = listOf(-0.2f, 0.2f).flatMap { dx -> listOf(-0.2f, 0.2f).flatMap { dy -> listOf(-0.2f, 0.2f).map { dz -> Vector3f(x + dx, dy, dz) } } }
            FracturePiece("shard$i", i, hull, Vector3f(x, 0f, 0f), volume = 0.064f, anchored = anchored && i == 0)
        },
    )

    private val fractures = HashMap<String, FractureData>()

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    private fun crate(
        fracture: String = "crate.skfracture",
        source: FractureSource = FractureSource.AUTO,
        parts: List<String> = listOf("shard0", "shard1"),
    ) = GameObject("Crate").apply {
        addComponent(Transform(Vector3f(0f, 1f, 0f)))
        addComponent(RigidBody3D(8f))
        addComponent(BoxCollider3D(Vector3f(0.5f, 0.25f, 0.25f)))
        addComponent(RenderComponent(model = `3dModel`("crate.glb", parts.map { MeshPart(name = it) })))
        addComponent(DestructibleComponent(mode = DestructionMode.SHATTER, fracture = fracture, fractureSource = source, breakImpulse = 2f))
    }.also { scene.addChild(it) }

    private fun start(backend: PhysicsBackend = PhysicsBackend.BULLET, withDebris: Boolean = true) {
        val world = PhysicsBackends.create(backend).also { worlds += it }
        val physics = PhysicsSystem(mockk(relaxed = true), events, world)
        destruction = DestructionSystem(
            events, warn = { warnings += it }, queries = { physics.queries },
            debris = if (withDebris) debris else null, fractures = { fractures[it] },
        )
        scene.addComponent(ScenePhysicsComponent().apply { gravity.set(0f, 0f, 0f) })
        events.subscribe<Fractured> { fractured += it }
        manager.addSystem(physics)
        manager.addSystem(destruction)
        manager.addSystem(debris)
        manager.loadScene(scene)
        manager.start()
        scene.start()
        repeat(2) { manager.update(1f / 60f) }
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun Shatter_ReplacesThePropWithItsPiecesFlyingApart(backend: PhysicsBackend) {
        fractures["crate.skfracture"] = data()
        val crate = crate()
        start(backend)

        destruction.breakNow(crate, Vector3f(0f, 1f, 0f))
        repeat(3) { manager.update(1f / 60f) }

        assertTrue(crate.isDead && crate.parent == null)
        assertTrue(crate.getComponent<DestructibleComponent>()!!.broken)
        assertEquals(DestructionMode.SHATTER, fractured.single().mode)
        assertEquals(2, fractured.single().pieces)
        val pieces = scene.children.filter { it.name.startsWith("Crate piece") }
        assertEquals(2, pieces.size)
        assertEquals(2, debris.activeCount)
        val (left, right) = pieces.sortedBy { it.getComponent<RigidBody3D>()!!.rawBody!!.getLocation(Vector3f()).x }
        // At their places in the prop's frame, pushed 2 m/s apart from the break point at the prop's centre
        assertEquals(1f, left.getComponent<RigidBody3D>()!!.rawBody!!.getLocation(Vector3f()).y, 0.05f)
        assertEquals(-2f, left.getComponent<RigidBody3D>()!!.linearVelocity.x, 0.1f)
        assertEquals(2f, right.getComponent<RigidBody3D>()!!.linearVelocity.x, 0.1f)
        // Each takes its share of the prop's 8 kg
        assertEquals(4f, left.getComponent<RigidBody3D>()!!.mass, 1e-4f)
        assertTrue(warnings.isEmpty(), "$warnings")
    }

    @Test
    fun AnchoredPiece_StaysAsTheRemains() {
        fractures["crate.skfracture"] = data(anchored = true)
        val crate = crate()
        start()

        destruction.breakNow(crate, Vector3f(0f, 1f, 0f))
        manager.update(1f / 60f)

        // The prop stays as an invisible, bodiless marker of its break (§9), beside its remains
        assertEquals(listOf("Crate", "Crate (remains)", "Crate piece 1"), scene.children.map { it.name }.filter { it.startsWith("Crate") })
        assertFalse(crate.isVisible)
        assertEquals(null, crate.getComponent<RigidBody3D>())
        assertEquals(1, debris.activeCount)
    }

    @Test
    fun CannotShatter_RemovedInsteadWithAWarning() {
        fractures["crate.skfracture"] = data()
        fractures["empty.skfracture"] = FractureData()
        val missing = crate(fracture = "missing.skfracture")
        val empty = crate(fracture = "empty.skfracture")
        val noParts = crate(parts = listOf("shard0"))
        start()

        listOf(missing, empty, noParts).forEach { destruction.breakNow(it, Vector3f()) }
        repeat(2) { manager.update(1f / 60f) }

        // Runtime fracture has its own path and tests (RuntimeBreakTest)
        assertEquals(List(3) { DestructionMode.REMOVE }, fractured.map { it.mode })
        assertTrue(listOf(missing, empty, noParts).all { it.isDead })
        assertEquals(0, debris.activeCount)
        assertEquals(3, warnings.size, "$warnings")
    }

    @Test
    fun NoDebrisSystem_Removes() {
        fractures["crate.skfracture"] = data()
        val crate = crate()
        start(withDebris = false)

        destruction.breakNow(crate, Vector3f())
        manager.update(1f / 60f)

        assertEquals(DestructionMode.REMOVE, fractured.single().mode)
        assertFalse(scene.children.any { it.name.startsWith("Crate piece") })
    }
}
