package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.FoliageLayer
import com.pafoid.skate.engine.ecs.components.FoliagePlacement
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.render.vegetation.FoliageCacheStore
import com.pafoid.skate.engine.render.vegetation.FoliageCell
import com.pafoid.skate.engine.render.vegetation.SurfaceHitMode
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/**
 * REN-38 slice 38c (REN-29 task 17): `MESH` foliage stands on static colliders through the real physics world, in edit
 * mode (the scene never starts), bakes again after edits, and loads its placement cache without raycasting.
 */
class FoliageMeshPlacementTest {
    private val events = EventSystem()
    private val scene = Scene()
    private val manager = SystemManager()
    private val dt = 1f / 60f
    private val warnings = mutableListOf<String>()
    private val store = MemoryStore()
    private lateinit var physics: PhysicsSystem
    private var rays = 0

    private class MemoryStore : FoliageCacheStore {
        val files = HashMap<String, ByteArray>()
        override fun read(guid: String) = files[guid]
        override fun write(guid: String, bytes: ByteArray) { files[guid] = bytes }
    }

    /** Counts the rays foliage casts. */
    private fun counted(q: ScenePhysicsQueries) = object : ScenePhysicsQueries by q {
        override fun raycastAll(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: com.pafoid.skate.engine.physics3d.IPhysicsBody3D?) =
            q.raycastAll(from, to, layerMask, excludeBody).also { rays++ }
    }

    private fun box(name: String, at: Vector3f, half: Vector3f, mass: Float) = GameObject(name).apply {
        addComponent(Transform(Vector3f(at)))
        addComponent(RigidBody3D(mass))
        addComponent(BoxCollider3D(Vector3f(half)))
    }.also { scene.addChild(it) }

    // The floor's top is at y = 0, the platform's at y = 4 (x 1..5, z −2..2), the dynamic crate's at y = 1
    private val floor = box("Floor", Vector3f(0f, -0.5f, 0f), Vector3f(10f, 0.5f, 10f), 0f)
    private val platform = box("Platform", Vector3f(3f, 2f, 0f), Vector3f(2f, 2f, 2f), 0f)
    private val crate = box("Crate", Vector3f(-2f, 0.5f, -2f), Vector3f(0.5f), 5f)

    private val patch = FoliageComponent(
        areaSizeX = 8f, areaSizeZ = 8f, placement = FoliagePlacement.MESH, areaHeight = 10f,
        layers = mutableListOf(FoliageLayer(densityPer100m2 = 400f, minSpacing = 0.5f)),
    )
    private val patchObject = GameObject("Ledges").addComponent(Transform(Vector3f(0f, 6f, 0f))).addComponent(patch)
        .also { scene.addChild(it) }

    private fun start(cache: FoliageCacheStore? = store): FoliageSystem {
        NativeLibraryLoader().loadNativeLibrary()
        scene.addComponent(ScenePhysicsComponent())
        physics = PhysicsSystem(mockk<DebugRenderer>(relaxed = true), events)
        val foliage = FoliageSystem(physicsQueries = { counted(physics.queries) }, warn = { warnings += it }).apply { cacheStore = cache }
        manager.addSystem(TransformSystem())
        manager.addSystem(physics)
        manager.addSystem(PhysicsFrameSystem(physics)) // moves edit-mode bodies after transform edits, as in Engine
        manager.addSystem(foliage)
        manager.loadScene(scene)
        manager.start()
        return foliage
    }

    private fun frames(n: Int) = repeat(n) { manager.update(dt) }

    private fun FoliageCell.points() = (0 until layers[0].count).map { Vector3f(layers[0].x(it), layers[0].y(it), layers[0].z(it)) }
    private fun points() = patch.runtime.cells.flatMap { it.points() }
    private fun onPlatform(p: Vector3f, platformX: Float = 3f) = abs(p.x - platformX) < 1.95f && abs(p.z) < 1.95f

    @Test
    fun editModeStaticColliders_AnswerRaycasts() {
        start()
        frames(1)
        assertTrue(!scene.isRunning)
        val hit = physics.queries.raycast(Vector3f(3f, 10f, 0f), Vector3f(3f, -10f, 0f))
        assertNotNull(hit, "static colliders are in the physics world in edit mode")
        assertSame(platform, hit!!.gameObject)
        assertEquals(4f, hit.point.y, 0.01f)
    }

    @Test
    fun top_StandsOnTheFirstStaticSurface_AndSkipsDynamicBodies() {
        start()
        frames(3)
        val points = points()
        assertTrue(points.size > 100, "placed: ${points.size}")
        assertTrue(points.all { abs(it.y) < 0.01f || abs(it.y - 4f) < 0.01f }, "only the floor and the platform top: ${points.map { it.y }.distinct()}")
        assertTrue(points.filter { onPlatform(it) }.all { abs(it.y - 4f) < 0.01f }, "TOP: nothing under the platform")
        assertTrue(points.none { abs(it.y - 1f) < 0.01f }, "never on the dynamic crate")
        assertTrue(points.any { abs(it.x + 2f) < 0.4f && abs(it.z + 2f) < 0.4f && abs(it.y) < 0.01f }, "under the crate, on the floor")
    }

    @Test
    fun all_StandsOnEveryLevel() {
        patch.surfaces = SurfaceHitMode.ALL
        start()
        frames(3)
        val under = points().filter { onPlatform(it) }
        assertTrue(under.any { abs(it.y - 4f) < 0.01f } && under.any { abs(it.y) < 0.01f }, "both the platform top and the floor under it")
    }

    @Test
    fun movingASurface_BakesAgainHalfASecondAfterTheEditEnds() {
        start()
        frames(3)
        val baked = patch.runtime.cells
        assertTrue(points().any { onPlatform(it) && abs(it.y - 4f) < 0.01f })

        // A drag: the platform moves every frame, so nothing bakes
        val transform = platform.getComponent<Transform>()!!
        repeat(60) { i -> transform.translation.set(3f - (i + 1) * 0.1f, 2f, 0f); frames(1) }
        assertSame(baked, patch.runtime.cells, "never during a drag")

        // Released at x = −3: 0.5 s later it bakes again
        frames(20)
        assertSame(baked, patch.runtime.cells, "still within the delay")
        frames(20)
        assertNotSame(baked, patch.runtime.cells)
        val points = points()
        assertTrue(points.filter { onPlatform(it, -3f) }.all { abs(it.y - 4f) < 0.01f } && points.any { onPlatform(it, -3f) })
        assertTrue(points.filter { onPlatform(it, 3f) }.all { abs(it.y) < 0.01f }, "the old place is floor again")
    }

    @Test
    fun aSavedBake_LoadsWithoutRaycasting_AndAStaleOneWhileRunningBakesWithOneWarning() {
        start()
        frames(3)
        val guid = patchObject.guid
        assertNotNull(store.files[guid], "saved after the bake")
        val placed = points()

        // Reload: the same scene and cache, nothing cast
        patch.runtime.clear()
        rays = 0
        frames(1)
        assertEquals(0, rays)
        assertEquals(placed, points())
        assertTrue(warnings.isEmpty())

        // Play with a stale cache (saved for other inputs: another key hash): baked again with one warning
        store.files[guid] = store.files[guid]!!.copyOf().also { it[10] = (it[10] + 1).toByte() }
        patch.runtime.clear()
        scene.start()
        rays = 0
        frames(3)
        assertTrue(rays > 0)
        assertEquals(1, warnings.size, "$warnings")
        assertEquals(placed, points())

        // "Rebake" ignores the (now fresh) cache, and warns no more
        patch.runtime.rebakeRequested = true
        rays = 0
        frames(3)
        assertTrue(rays > 0)
        assertEquals(1, warnings.size, "one warning per patch")
        assertEquals(placed, points())
    }
}
