package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.cpumesh.CpuMesh
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.FractureSource
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.Fractured
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.physics3d.destruction.DestructionSettings
import com.pafoid.skate.engine.physics3d.destruction.RuntimeBreakMathTest
import com.pafoid.skate.engine.physics3d.destruction.RuntimeFractureService
import com.pafoid.skate.engine.physics3d.fracture.FractureMesh
import com.pafoid.skate.engine.physics3d.fracture.RuntimeFractureReference
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.util.concurrent.Executor

class RuntimeBreakTest {
    private class Jobs(var sync: Boolean = true, var slowThread: Boolean = false) : Executor {
        val waiting = ArrayList<Runnable>()
        override fun execute(command: Runnable) {
            when {
                slowThread -> Thread { Thread.sleep(60); command.run() }.apply { isDaemon = true }.start()
                sync -> command.run()
                else -> waiting += command
            }
        }
        fun runAll() { val now = waiting.toList(); waiting.clear(); now.forEach { it.run() } }
    }

    private class Uploads : PieceMeshUploads {
        var uploaded = 0
        var released = 0
        override val available = true
        override fun tryUpload(mesh: FractureMesh, material: Material?) = MeshPart(vertices = mesh.positions, indices = mesh.indices).also { uploaded++ }
        override fun release(part: MeshPart) { released++ }
    }

    private val events = EventSystem()
    private val scene = Scene()
    private val manager = SystemManager()
    private val worlds = ArrayList<IPhysics3D>()
    private val fractured = mutableListOf<Fractured>()
    private val warnings = mutableListOf<String>()
    private val jobs = Jobs()
    private val uploads = Uploads()
    private var settings = DestructionSettings()
    private val debris = DebrisSystem(uploads = uploads)
    private lateinit var destruction: DestructionSystem
    private val dt = 1f / 60f

    /** A 1 m crate centred on its origin, 4×4×4 voxels (closed, 1152 triangles). */
    private val crateMesh = RuntimeBreakMathTest.centred(RuntimeFractureReference.block(4, 0.25f))
    private val meshes = HashMap<String, CpuMesh>().apply {
        put("crate.glb", CpuMesh(crateMesh.positions, crateMesh.normals, crateMesh.uvs, crateMesh.indices, crateMesh.materials, listOf("wood")))
        val open = crateMesh.indices.copyOf(crateMesh.indices.size - 3)
        put("open.glb", CpuMesh(crateMesh.positions, crateMesh.normals, crateMesh.uvs, open, crateMesh.materials.copyOf(open.size / 3), listOf("wood")))
    }

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    private fun crate(name: String = "Crate", at: Vector3f = Vector3f(0f, 5f, 0f), type: BodyType = BodyType.Dynamic, model: String = "crate.glb", parent: GameObject = scene) =
        GameObject(name).apply {
            guid = "$name-guid"
            addComponent(Transform(Vector3f(at)))
            addComponent(RigidBody3D(if (type == BodyType.Dynamic) 10f else 0f, type))
            addComponent(BoxCollider3D(Vector3f(0.5f)))
            addComponent(RenderComponent(model = `3dModel`(model, listOf(MeshPart(vertices = crateMesh.positions, material = Material(name = "wood"))))))
            addComponent(DestructibleComponent(mode = DestructionMode.SHATTER, integrity = 100f, breakImpulse = 1f))
        }.also { parent.addChild(it) }

    private fun floor() = GameObject("Floor").apply {
        addComponent(Transform(Vector3f(0f, -0.5f, 0f)))
        addComponent(RigidBody3D(0f, BodyType.Static))
        addComponent(BoxCollider3D(Vector3f(10f, 0.5f, 10f)))
    }.also { scene.addChild(it) }

    private fun start(backend: PhysicsBackend = PhysicsBackend.BULLET) {
        val world = PhysicsBackends.create(backend).also { worlds += it }
        val physics = PhysicsSystem(mockk(relaxed = true), events, world)
        destruction = DestructionSystem(
            events, warn = { warnings += it }, queries = { physics.queries }, debris = debris, fractures = { null },
            settings = { settings }, fractureService = RuntimeFractureService({ settings }, jobs), cpuMeshes = { meshes[it] },
        )
        scene.addComponent(ScenePhysicsComponent().apply { gravity.set(0f, 0f, 0f) })
        events.subscribe<Fractured> { fractured += it }
        manager.addSystem(physics)
        manager.addSystem(destruction)
        manager.addSystem(debris)
        manager.loadScene(scene)
        manager.start()
        scene.start()
        repeat(2) { manager.update(dt) }
    }

    private fun pieces(name: String = "Crate") = scene.children.filter { it.name.startsWith("$name piece") }

    @ParameterizedTest
    @MethodSource("allBackends")
    fun FlyingCrate_BreaksEntirelyIntoRuntimePieces(backend: PhysicsBackend) {
        val crate = crate()
        start(backend)

        destruction.breakNow(crate, Vector3f(0.5f, 5f, 0f))
        repeat(3) { manager.update(dt) }

        assertTrue(crate.isDead && crate.parent == null, "no support: no base, the crate goes")
        val event = fractured.single()
        assertEquals(DestructionMode.SHATTER, event.mode)
        assertEquals(4, event.pieces, "breakNow has no overkill: the minimum count")
        val pieces = pieces()
        assertTrue(pieces.size in 2..4)
        pieces.forEach { piece ->
            assertNotNull(piece.requireComponent<RigidBody3D>().rawBody)
            val d = piece.requireComponent<DestructibleComponent>()
            assertEquals(1, d.fractureDepth)
            assertEquals(FractureSource.RUNTIME, d.fractureSource)
            assertTrue(d.integrity < 100f)
            assertTrue(
                piece.children.single().requireComponent<RenderComponent>().model.orFail().mesh.isNotEmpty(),
                "its look was uploaded",
            )
        }
        assertTrue(uploads.uploaded >= pieces.size)
        assertEquals(4, com.pafoid.skate.engine.physics3d.destruction.RuntimeBreakMath.piecesOf(event.seed), "the seed carries the count")
        assertTrue(warnings.isEmpty(), "$warnings")
    }

    @Test
    fun TheCrateStaysSolidUntilItsPiecesArrive() {
        jobs.sync = false
        val crate = crate()
        start()

        destruction.breakNow(crate, Vector3f(0.5f, 5f, 0f))
        repeat(3) { manager.update(dt) }

        assertSame(scene, crate.parent)
        assertNotNull(crate.requireComponent<RigidBody3D>().rawBody)
        assertTrue(fractured.isEmpty())
        assertEquals(1, destruction.runtimeBreaksWaiting)
        jobs.runAll()
        manager.update(dt)
        assertTrue(crate.isDead)
        assertEquals(DestructionMode.SHATTER, fractured.single().mode)
    }

    @Test
    fun SlowWorker_PiecesStillArriveAtTheFirstStep() {
        jobs.slowThread = true
        val crate = crate()
        start()

        destruction.breakNow(crate, Vector3f(0.5f, 5f, 0f))
        manager.update(dt)

        assertTrue(crate.isDead, "the step waited for the worker instead of racing it")
        assertEquals(DestructionMode.SHATTER, fractured.single().mode)
        assertTrue(warnings.isEmpty(), "$warnings")
    }

    @Test
    fun NoResultWithinSixSteps_RemovedInstead() {
        jobs.sync = false
        val crate = crate()
        start()

        destruction.breakNow(crate, Vector3f(0.5f, 5f, 0f))
        repeat(5) { manager.update(dt) }
        assertSame(scene, crate.parent)
        repeat(2) { manager.update(dt) }

        assertTrue(crate.isDead)
        assertEquals(DestructionMode.REMOVE, fractured.single().mode)
        assertEquals(0, destruction.runtimeBreaksWaiting)
    }

    @Test
    fun UnsuitableMesh_RemovedWithAWarning() {
        val crate = crate(model = "open.glb")
        val missing = crate(name = "Ghost", at = Vector3f(3f, 5f, 0f), model = "missing.glb")
        val other = crate(name = "Other", at = Vector3f(6f, 5f, 0f), model = "open.glb")
        start()

        destruction.breakNow(crate, Vector3f())
        destruction.breakNow(other, Vector3f())
        destruction.breakNow(missing, Vector3f())
        repeat(2) { manager.update(dt) }

        assertEquals(List(3) { DestructionMode.REMOVE }, fractured.map { it.mode })
        assertTrue(crate.isDead && missing.isDead && other.isDead)
        listOf("'Crate'", "'Ghost'", "'Other'").forEach { name ->
            assertEquals(1, warnings.count { name in it }, "$name: $warnings")
        }
        assertTrue(warnings.any { "missing.glb" in it }, "the model that could not be read is named: $warnings")
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun StaticCrateOnTheFloor_KeepsABaseAwayFromTheHit(backend: PhysicsBackend) {
        floor()
        val crate = crate(at = Vector3f(0f, 0.5f, 0f), type = BodyType.Static)
        crate.guid = "static-crate-guid"
        start(backend)

        destruction.breakNow(crate, Vector3f(0.5f, 0.6f, 0f))
        repeat(2) { manager.update(dt) }

        assertSame(scene, crate.parent)
        assertFalse(crate.isVisible)
        assertNull(crate.getComponent<RigidBody3D>())
        assertTrue(crate.requireComponent<DestructibleComponent>().broken)
        val remains = scene.children.single { it.name == "Crate (remains)" }
        assertEquals(BodyType.Static, remains.requireComponent<RigidBody3D>().bodyType)
        val at = remains.requireComponent<Transform>().translation
        val hull = remains.requireComponent<CompoundHullCollider3D>().hulls.single().map { Vector3f(it).add(at) }
        assertEquals(0f, hull.minOf { it.y }, 1e-3f, "stands on the floor")
        assertEquals(-0.5f, hull.minOf { it.x }, 1e-3f, "reaches the side away from the hit")
        assertEquals(-0.5f, hull.minOf { it.z }, 1e-3f)
    }

    @Test
    fun SavedBreak_RebuildsTheSameBaseOnLoad() {
        floor()
        val crate = crate(at = Vector3f(0f, 0.5f, 0f), type = BodyType.Static)
        start()
        destruction.breakNow(crate, Vector3f(0.5f, 0.6f, 0f))
        repeat(2) { manager.update(dt) }
        val first =
            scene.children.single { it.name == "Crate (remains)" }.requireComponent<CompoundHullCollider3D>().hulls
        val saved = crate.requireComponent<DestructibleComponent>()

        val loaded = Scene().apply { addComponent(ScenePhysicsComponent().apply { gravity.set(0f, 0f, 0f) }) }
        val again = GameObject("Crate").apply {
            addComponent(Transform(Vector3f(0f, 0.5f, 0f)))
            addComponent(RigidBody3D(0f, BodyType.Static))
            addComponent(BoxCollider3D(Vector3f(0.5f)))
            addComponent(RenderComponent(model = `3dModel`("crate.glb", emptyList())))
            addComponent(
                DestructibleComponent(mode = DestructionMode.SHATTER, broken = true, fractureSeed = saved.fractureSeed).also {
                    it.fracturePoint.set(saved.fracturePoint)
                },
            )
        }
        loaded.addChild(again)
        manager.loadScene(loaded)
        loaded.start()
        repeat(2) { manager.update(dt) }

        assertFalse(again.isVisible)
        assertNull(again.getComponent<RigidBody3D>())
        val rebuilt =
            loaded.children.single { it.name == "Crate (remains)" }.requireComponent<CompoundHullCollider3D>().hulls
        assertEquals(first, rebuilt, "byte-identical base")
        assertTrue(loaded.children.none { it.name.startsWith("Crate piece") }, "only the remains come back")
    }

    @Test
    fun CrateUnderAStaticParent_KeepsTheParentSide() {
        val fence = GameObject("Fence").apply { addComponent(Transform(Vector3f(-3f, 5f, 0f))) }.also { scene.addChild(it) }
        val post = crate(name = "Post", at = Vector3f(3f, 0f, 0f), type = BodyType.Static, parent = fence)
        post.guid = "post-guid"
        start()

        destruction.breakNow(post, Vector3f(3.5f, 5f, 0f))
        repeat(2) { manager.update(dt) }

        val remains = fence.children.single { it.name == "Post (remains)" }
        val world = com.pafoid.skate.engine.physics3d.WorldPose.of(remains).position
        assertTrue(world.x < 0.5f, "$world")
        assertEquals(5f, world.y, 0.5f, "placed in the world, not at the parent's offset twice")
    }

    @ParameterizedTest
    @ValueSource(strings = ["Crate-guid", "probe-77", "probe-148", "probe-228"])
    fun Refracture_PiecesBreakAgain_UntilTheDepthLimit(guid: String) {
        val crate = crate()
        crate.guid = guid
        start()
        destruction.breakNow(crate, Vector3f(0.5f, 5f, 0f))
        repeat(2) { manager.update(dt) }
        val piece = pieces().maxBy { it.requireComponent<DestructibleComponent>().integrity }
        fractured.clear()

        destruction.breakNow(piece, Vector3f(piece.requireComponent<Transform>().translation))
        repeat(2) { manager.update(dt) }

        assertEquals(DestructionMode.SHATTER, fractured.single().mode)
        assertFalse(piece in scene.children)
        val grandchildren = pieces().filter { it.requireComponent<DestructibleComponent>().fractureDepth == 2 }
        assertTrue(grandchildren.isNotEmpty())

        fractured.clear()
        val small = grandchildren.first()
        destruction.breakNow(small, Vector3f(small.requireComponent<Transform>().translation))
        repeat(2) { manager.update(dt) }
        assertEquals(DestructionMode.REMOVE, fractured.single().mode)
        assertFalse(small in scene.children)
    }

    @Test
    fun Refracture_AFrozenPiece_BreaksLikeOneAtRest() {
        val crate = crate()
        start()
        destruction.breakNow(crate, Vector3f(0.5f, 5f, 0f))
        repeat(2) { manager.update(dt) }
        val piece = pieces().maxBy { it.requireComponent<DestructibleComponent>().integrity }
        checkNotNull(piece.requireComponent<RigidBody3D>().rawBody).isKinematic = true
        fractured.clear()

        destruction.breakNow(piece, Vector3f(piece.requireComponent<Transform>().translation))
        repeat(2) { manager.update(dt) }

        assertEquals(DestructionMode.SHATTER, fractured.single().mode)
    }

    @Test
    fun FamilyBudget_LaterBreaksTurnToDust() {
        val crate = crate()
        start()
        destruction.breakNow(crate, Vector3f(0.5f, 5f, 0f))
        repeat(2) { manager.update(dt) }
        val count = fractured.single().pieces
        fractured.clear()
        settings = DestructionSettings(familyPieceBudget = count + 1)

        val piece = pieces().first()
        destruction.breakNow(piece, Vector3f(piece.requireComponent<Transform>().translation))
        repeat(2) { manager.update(dt) }

        assertEquals(DestructionMode.REMOVE, fractured.single().mode)
    }

    @Test
    fun BreakNow_WithAServerSeed_CutsTheSameAndReportsSeedAndImpulse() {
        floor()
        val a = crate(name = "A", at = Vector3f(-2f, 0.5f, 0f), type = BodyType.Static)
        val b = crate(name = "B", at = Vector3f(2f, 0.5f, 0f), type = BodyType.Static)
        start()
        val seed = com.pafoid.skate.engine.physics3d.destruction.RuntimeBreakMath.packSeed(0x5EED_0000L, 6)

        destruction.breakNow(a, Vector3f(-1.5f, 0.6f, 0f), impulse = 9f, seed = seed)
        destruction.breakNow(b, Vector3f(2.5f, 0.6f, 0f), impulse = 9f, seed = seed)
        repeat(2) { manager.update(dt) }

        assertEquals(listOf(seed, seed), fractured.map { it.seed })
        assertEquals(listOf(9f, 9f), fractured.map { it.impulse })
        assertEquals(seed, a.requireComponent<DestructibleComponent>().fractureSeed)
        val hulls = listOf("A", "B").map { n ->
            scene.children.single { it.name == "$n (remains)" }.requireComponent<CompoundHullCollider3D>().hulls
        }
        assertEquals(hulls[0], hulls[1], "the same seed and local point give the same cut")
    }

    @Test
    fun ShowBroken_CutsTheBaseAgainWithoutEventsOrDebris() {
        floor()
        val crate = crate(at = Vector3f(0f, 0.5f, 0f), type = BodyType.Static)
        start()
        val seed = com.pafoid.skate.engine.physics3d.destruction.RuntimeBreakMath.packSeed(0x5EED_0000L, 6)

        destruction.showBroken(crate, seed, Vector3f(0.5f, 0.1f, 0f))
        repeat(2) { manager.update(dt) }

        assertFalse(crate.isVisible)
        assertNull(crate.getComponent<RigidBody3D>())
        assertEquals(1, scene.children.count { it.name == "Crate (remains)" })
        assertTrue(pieces().isEmpty())
        assertTrue(fractured.isEmpty())
    }

    @Test
    fun BreakLeavingNothing_ClearsTheSavedCut() {
        val crate = crate()
        start()

        destruction.breakNow(crate, Vector3f(0.5f, 5f, 0f))
        repeat(3) { manager.update(dt) }

        assertTrue(fractured.single().seed != 0L, "reported for clients")
        assertEquals(0L, crate.requireComponent<DestructibleComponent>().fractureSeed, "nothing to show again on load")
    }

    companion object {

        @JvmStatic
        fun allBackends(): List<PhysicsBackend> = PhysicsBackend.entries
    }
}
