package com.pafoid.skate.editor.navigation

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.navigation.NavAssets
import com.pafoid.skate.engine.assets.navigation.NavFormat
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.navigation.FakeNavWorld
import com.pafoid.skate.engine.gameplay.navigation.NavBaker
import com.pafoid.skate.engine.gameplay.navigation.NavSources
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.TimeUnit

/**
 * EDT-167: the Navigation inspector's Bake runs off the UI thread. The worker bakes; every physics query it makes is
 * run on the main thread within a per-frame budget; the grid is saved beside the scene and the component points at it.
 */
class NavBakesTest {
    @TempDir
    lateinit var dir: File

    private val projectDir by lazy { File(dir, "Game").also { ProjectLayout.create(it) } }
    private val paths by lazy { AssetPaths().apply { projectRoot = projectDir.absoluteFile; engineDefaults = EngineDefaultResolver() } }

    private val world = FakeNavWorld().apply {
        floor(4f)
        box(-0.25f, 0f, -4f, 0.25f, 2f, 1f, "Wall")
    }

    /** The fake world, recording the threads its queries run on. */
    private val queryThreads = CopyOnWriteArraySet<Thread>()
    private val recording = object : ScenePhysicsQueries by world {
        override fun raycastAll(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): List<PhysicsHit> {
            queryThreads += Thread.currentThread()
            return world.raycastAll(from, to, layerMask, excludeBody)
        }

        override fun overlap(shape: ColliderShape, position: Vector3f, rotation: Quaternionf, layerMask: Int, excludeBody: IPhysicsBody3D?): List<GameObject> {
            queryThreads += Thread.currentThread()
            return world.overlap(shape, position, rotation, layerMask, excludeBody)
        }
    }

    private val scene = Scene("Arena")
    private val navObject = GameObject("Navigation").addComponent(Transform())
        .addComponent(NavigationComponent(size = Vector3f(8f, 6f, 8f), cellSize = 0.5f))
    private val nav get() = navObject.getComponent<NavigationComponent>()!!
    private val workers = CopyOnWriteArraySet<Thread>()
    private val setNavData = mutableListOf<Pair<NavigationComponent, String>>()
    private val bakes = NavBakes(
        queries = { recording },
        paths = { paths },
        setNavData = { n, guid -> setNavData += n to guid; n.navData = guid },
        launch = { work -> NavBakeJob.THREAD(Runnable { workers += Thread.currentThread(); work.run() }) },
    )

    init {
        scene.addChild(navObject)
        world.solids.forEach { scene.addChild(it.go) } // the level's static objects are in the scene
    }

    @AfterEach
    fun tearDown() {
        bakes.job(nav)?.cancel()
        NavAssets.clear()
    }

    /** Runs editor frames until the bake ends; returns how many it took. */
    private fun frames(budgetNanos: Long = NavBakes.FRAME_BUDGET_NANOS): Int {
        var n = 0
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
        while (bakes.job(nav) != null) {
            bakes.update(scene, budgetNanos)
            n++
            check(System.nanoTime() < deadline) { "the bake did not end" }
        }
        return n
    }

    @Test
    fun Bake_RunsOnAWorker_PhysicsOnlyOnTheMainThread_AndSavesBesideTheScene() {
        val main = Thread.currentThread()
        assertTrue(bakes.start(scene, navObject))
        assertNotNull(bakes.job(nav))
        assertFalse(bakes.start(scene, navObject), "one bake at a time per Navigation")
        val frameCount = frames()

        assertEquals(setOf(main), queryThreads, "the physics world is only queried on the main thread")
        assertEquals(1, workers.size)
        assertTrue(workers.none { it === main }, "the bake itself runs on a worker")
        assertTrue(frameCount >= 1)

        val grid = nav.grid!!
        val expected = NavBaker.bake(nav.bakeSettings(Vector3f()), world, world.isStatic, grid.sourceHash)
        assertEquals(expected.walkableCount, grid.walkableCount, "the same grid as a bake on the main thread")
        assertEquals(expected.spanCount, grid.spanCount)
        assertEquals(NavSources.hash(scene, nav.bakeSettings(Vector3f())), grid.sourceHash, "stamped with the level it was baked from")
        assertEquals(grid.walkableCount, nav.bakedCells)

        val file = File(ProjectLayout.scenesDir(projectDir), "Arena.${NavFormat.EXTENSION}")
        assertTrue(file.isFile)
        val guid = AssetMeta.read(file)!!.guid.value
        assertEquals(listOf(nav to guid), setNavData, "the component points at the saved grid, through one field edit")
        assertEquals(grid.walkableCount, NavAssets.get(guid, paths)!!.walkableCount)
        assertEquals(NavBakes.Outcome.Saved("Scenes/Arena.${NavFormat.EXTENSION}", (bakes.outcome(nav) as NavBakes.Outcome.Saved).millis), bakes.outcome(nav))
    }

    @Test
    fun Frames_StayWithinTheirBudget_WhileTheWorkerBakes() {
        // A tiny budget: the bake spreads over many frames, none of which waits for the worker much longer.
        val budget = TimeUnit.MICROSECONDS.toNanos(200)
        // A first bake loads the bake and save classes; first in a fresh test JVM that took 160 ms in one frame.
        bakes.start(scene, navObject)
        frames()
        bakes.start(scene, navObject)
        var longest = 0L
        var frames = 0
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
        while (bakes.job(nav) != null) {
            val t = System.nanoTime()
            bakes.update(scene, budget)
            longest = maxOf(longest, System.nanoTime() - t)
            frames++
            check(System.nanoTime() < deadline)
        }
        assertTrue(frames > 10, "spread over frames: $frames")
        assertTrue(longest < TimeUnit.MILLISECONDS.toNanos(50), "no frame blocks on the bake: ${longest / 1_000} µs")
        assertNotNull(nav.grid)
    }

    @Test
    fun Rebake_ReusesTheComponentsFile_AndItsGuid() {
        bakes.start(scene, navObject)
        frames()
        val guid = nav.navData
        world.box(1f, 0f, 1f, 2f, 2f, 2f, "Crate").also { scene.addChild(it.go) }
        bakes.start(scene, navObject)
        frames()
        assertEquals(guid, nav.navData)
        assertEquals(1, setNavData.size, "the reference did not change: no second edit")
        assertEquals(listOf("Arena.${NavFormat.EXTENSION}"), ProjectLayout.scenesDir(projectDir).list()!!.filter { it.endsWith(".nav") })
    }

    @Test
    fun Cancel_EndsTheWorker_KeepsThePreviousGrid_AndSavesNothing() {
        val gate = CompletableFuture<Unit>()
        val slow = NavBakes({ recording }, { paths }, { n, g -> setNavData += n to g }, launch = { work ->
            NavBakeJob.THREAD(Runnable { gate.get(); work.run() })
        })
        assertTrue(slow.start(scene, navObject))
        slow.cancel(nav)
        gate.complete(Unit)
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (slow.job(nav) != null) {
            slow.update(scene)
            check(System.nanoTime() < deadline)
        }
        assertEquals(NavBakes.Outcome.Cancelled, slow.outcome(nav))
        assertNull(nav.grid)
        assertTrue(setNavData.isEmpty())
        assertEquals(emptyList<String>(), ProjectLayout.scenesDir(projectDir).list()!!.filter { it.endsWith(".nav") })
    }

    @Test
    fun PlayOrAnotherScene_CancelsTheBake() {
        bakes.start(scene, navObject)
        scene.isRunning = true
        frames()
        assertEquals(NavBakes.Outcome.Cancelled, bakes.outcome(nav))
        assertFalse(bakes.start(scene, navObject), "no bake in Play")
        scene.isRunning = false

        bakes.start(scene, navObject)
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (bakes.job(nav) != null) {
            bakes.update(Scene("Other"))
            check(System.nanoTime() < deadline)
        }
        assertEquals(NavBakes.Outcome.Cancelled, bakes.outcome(nav))
    }

    @Test
    fun WithoutPhysics_NothingStarts() {
        val none = NavBakes({ null }, { paths }, { _, _ -> })
        assertFalse(none.start(scene, navObject))
        assertNull(none.job(nav))
    }

    @Test
    fun Target_TheComponentsFile_ElseTheScenes_ElseOnePerObject() {
        val root = projectDir
        val scenes = ProjectLayout.scenesDir(root)
        val own = File(scenes, "Custom.nav")
        assertEquals(own, NavBakes.target(root, "Arena", "Navigation", own, emptySet()))
        assertEquals(File(scenes, "Arena.nav"), NavBakes.target(root, "Arena", "Navigation", null, emptySet()))
        assertEquals(File(scenes, "Arena.nav"), NavBakes.target(root, "Arena", "Navigation", File(dir, "elsewhere.nav"), emptySet()), "only project files")

        val taken = File(scenes, "Arena.nav").also { NavFormat.write(it, world.let { w -> NavBaker.bake(nav.bakeSettings(Vector3f()), w, w.isStatic) }) }
        val guid = com.pafoid.skate.engine.assets.AssetRegistry(root).register(taken).value
        assertEquals(taken, NavBakes.target(root, "Arena", "Upper Floor", null, emptySet()), "an unused file is reused")
        assertEquals(File(scenes, "Arena_Upper Floor.nav"), NavBakes.target(root, "Arena", "Upper Floor", null, setOf(guid)))
        assertEquals(File(scenes, "Level_1.nav"), NavBakes.target(root, "Level/1", "Nav<2>", null, emptySet()), "unsafe characters replaced")
    }

    @Test
    fun Status_NotBaked_ThenBaked_ThenStaleOnceAStaticColliderMoves() {
        val wall = GameObject("Wall").addComponent(Transform()).addComponent(BoxCollider3D(Vector3f(1f)))
        scene.addChild(wall)
        var now = 0L
        val hashes = LevelHashes(intervalMs = 500, clock = { now })
        assertEquals(NavBakeState.NOT_BAKED, NavBakeStatus.of(NavigationOverlay.gridOf(nav, paths), hashes.of(scene, navObject, nav)))

        bakes.start(scene, navObject)
        frames()
        hashes.invalidate(nav)
        assertEquals(NavBakeState.BAKED, NavBakeStatus.of(NavigationOverlay.gridOf(nav, paths), hashes.of(scene, navObject, nav)))

        wall.getComponent<Transform>()!!.worldMatrix.translation(2f, 0f, 0f)
        assertEquals(NavBakeState.BAKED, NavBakeStatus.of(nav.grid, hashes.of(scene, navObject, nav)), "the hash is reused for a moment")
        now += 600
        assertEquals(NavBakeState.STALE, NavBakeStatus.of(nav.grid, hashes.of(scene, navObject, nav)))

        nav.grid = null
        assertNotNull(NavigationOverlay.gridOf(nav, paths), "without a baked grid, the saved .nav")
        nav.navData = ""
        assertNull(NavigationOverlay.gridOf(nav, paths))
    }

    @Test
    fun MainThreadQueries_AWorkersQueryWaitsForServe_AndCancelReleasesIt() {
        val bridge = MainThreadQueries(world)
        val down = Vector3f(0f, -1f, 0f)
        val answer = CompletableFuture.supplyAsync { bridge.raycastAll(Vector3f(0f, 5f, 0f), down) }
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!answer.isDone) {
            bridge.serve(TimeUnit.MILLISECONDS.toNanos(1))
            check(System.nanoTime() < deadline)
        }
        assertEquals(listOf("Wall", "Floor"), answer.get().map { it.gameObject?.name }, "the wall's top, then the floor")
        assertEquals(1, bridge.raycastAllCount)

        val waiting = CompletableFuture.supplyAsync { bridge.raycastAll(Vector3f(0f, 5f, 0f), down) }
        Thread.sleep(20)
        bridge.cancel()
        val error = assertThrows(java.util.concurrent.ExecutionException::class.java) { waiting.get(10, TimeUnit.SECONDS) }
        assertTrue(error.cause is CancellationException)
        assertThrows(CancellationException::class.java) { bridge.raycastAll(Vector3f(0f, 5f, 0f), down) }
    }
}
