package com.pafoid.skate.game.player

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.trails.TrailGround
import com.pafoid.skate.engine.gameplay.trails.TrailStampSink
import com.pafoid.skate.engine.gameplay.trails.TrailWriters
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.game.prefabs.SkateboardShape
import io.mockk.every
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * GPL-50, rule 12: a new project's MainScene has sand and snow to leave trails in, and its board and skater write
 * them, with nothing added by hand. The objects come from the real `spawnDefaultsSync`; their terrains are built and
 * queried headless, and the board, the walk and a bail run through the real writers into the terrains' trails.
 */
class MainSceneTrailsTest {

    private val assetsManager = mockk<AssetsManager>(relaxed = true)
    private val sceneManager = mockk<SceneManager>(relaxed = true)
    private val engine = mockk<Engine>().also {
        every { it.assetsManager } returns assetsManager
        every { it.sceneManager } returns sceneManager
        every { it.logger } returns LoggerService()
    }

    init {
        val model = `3dModel`(mesh = listOf(), skeleton = Skeleton(Bone(0, "root"), 1))
        every { assetsManager.loadModel(any()) } returns model
        every { assetsManager.getModel(any()) } returns model
        every { assetsManager.loadAnimationSync(any()) } returns Animation("idle", emptyList(), 1.0f, "anim/idle")
        every { assetsManager.getTexture(any()) } returns Texture()
        every { assetsManager.getBundledTexture(any()) } returns Texture()
        every { sceneManager.createNewScene(any(), any()) } answers { Scene(firstArg()) }
    }

    private val spawned = PrefabsGenerator(engine).spawnDefaultsSync()
    private fun named(name: String) = spawned.single { it.name == name }
    private val sand = named(PrefabsGenerator.SAND_PATCH)
    private val snow = named(PrefabsGenerator.SNOW_PATCH)
    private val surfaces = SurfaceQueries()

    init {
        listOf(sand, snow).forEach { go ->
            val t = go.getComponent<Transform>()!!
            t.worldMatrix.translation(t.translation)
            val terrain = go.getComponent<TerrainComponent>()!!
            terrain.runtime.ensureBuilt(terrain.key(1L), parallel = false)
        }
        surfaces.refresh(listOf(sand, snow), null, 0f)
    }

    private fun centre(go: GameObject) = go.getComponent<Transform>()!!.translation

    /** Trail depth at world ([x], [z]) in [go]'s terrain. */
    private fun depth(go: GameObject, x: Float, z: Float): Float {
        val c = centre(go)
        return go.getComponent<TerrainComponent>()!!.runtime.trails.depthAt(x - c.x, z - c.z)
    }

    /** The patches are flat at y = 0 west of the floor (x < -20); the floor is not a terrain. */
    private val ground = TrailGround { x, y, _, reach -> x < -PrefabsGenerator.PARK_SIZE / 2f && y >= 0f && y - reach <= 0f }
    private val sink = TrailStampSink { ax, az, bx, bz, radius, strength, kind -> surfaces.stamp(ax, az, bx, bz, radius, strength, kind) }

    @Test
    fun `MainScene has a sand patch and a snow patch, level with the floor, off its west edge`() {
        assertEquals(2, surfaces.terrainCount)
        assertEquals(SurfaceTypes.SAND, surfaces.surfaceAt(centre(sand).x, centre(sand).z))
        assertEquals(SurfaceTypes.SNOW, surfaces.surfaceAt(centre(snow).x, centre(snow).z))
        val half = PrefabsGenerator.TRAIL_PATCH_SIZE / 2f
        listOf(sand, snow).forEach {
            assertEquals(-PrefabsGenerator.PARK_SIZE / 2f, centre(it).x + half, 1e-4f, "${it.name} starts at the floor's west edge")
            assertEquals(0f, centre(it).y, "level with the floor top")
        }
        assertEquals(SurfaceTypes.SAND, surfaces.surfaceAt(-20.5f, -1f), "sand right off the edge")
        assertEquals(SurfaceTypes.SNOW, surfaces.surfaceAt(-20.5f, 1f), "snow beside it")
        assertEquals(PrefabsGenerator.SAND_PATCH, spawned.filter { it.getComponent<TerrainComponent>() != null }.first().name)
    }

    @Test
    fun `the board and the skater write trails out of the box`() {
        val board = named("Skateboard").getComponent<TrailWriterComponent>()!!
        assertTrue(board.wheels && !board.feet)
        assertEquals(SkateboardShape.WHEEL_X, board.wheelHalfTrack)
        assertEquals(SkateboardShape.TRUCK_Z, board.wheelHalfBase)
        val skater = named("Skater").getComponent<TrailWriterComponent>()!!
        assertTrue(skater.feet && !skater.wheels)
    }

    @Test
    fun `riding off the floor across the sand and the snow leaves wheel lines in both`() {
        val board = named("Skateboard")
        val c = board.getComponent<TrailWriterComponent>()!!
        val boardY = -c.wheelHeight
        listOf(-6f to sand, 6f to snow).forEach { (z, patch) ->
            c.reset()
            // Heading west (-X): the board's nose (+Z) turned to -X.
            var x = -18f
            while (x > -31f) {
                TrailWriters.wheels(c, Matrix4f().translation(x, boardY, z).rotateY(-Math.PI.toFloat() / 2f), ground)
                TrailWriters.flush(c, ground, sink)
                x -= 0.15f
            }
            // Turned to -X, the wheels are at z ± WHEEL_X.
            val line = z + SkateboardShape.WHEEL_X
            assertTrue(depth(patch, -25f, line) > 0f, "${patch.name}: a wheel line (${depth(patch, -25f, line)})")
            assertEquals(0f, depth(patch, -25f, z), "${patch.name}: none between the wheels")
        }
        assertTrue(depth(snow, -25f, 6.08f) > depth(sand, -25f, -5.92f), "deeper in snow (12 cm) than in sand (4 cm)")
    }

    @Test
    fun `walking onto the snow leaves footprints and a bail on the sand leaves a crater`() {
        val skater = named("Skater")
        val c = skater.getComponent<TrailWriterComponent>()!!
        val feet = Vector3f(-18f, 0f, 4f)
        val west = Vector3f(-1f, 0f, 0f)
        var t = 0f
        while (feet.x > -28f) {
            t += 1f / 60f
            feet.x -= 1.4f / 60f
            TrailWriters.stride(c, feet, west, grounded = true, dt = 1f / 60f, now = t)
            TrailWriters.flush(c, ground, sink)
        }
        val printed = (0 until 160).count { i -> listOf(3.89f, 4.11f).any { z -> depth(snow, -20.05f - i * 0.05f, z) > 0f } }
        assertTrue(printed > 20, "footprints along the walk on the snow: $printed texels")
        assertFalse((0 until 160).any { i -> depth(snow, -20.05f - i * 0.05f, 4f) > 0f }, "between the feet stays clean")

        SkateBailCrater.queue(c, Vector3f(-24f, 0f, -3f), Vector3f(0f, 0f, 1f), Vector3f(-7f, -2f, 0f))
        TrailWriters.flush(c, ground, sink)
        assertTrue(depth(sand, -24.5f, -3f) > 0.03f, "a deep crater along the fall (-X): ${depth(sand, -24.5f, -3f)}")
    }

    @Test
    fun `a bail is noticed once, on entering it`() {
        assertTrue(SkateBailCrater.entered(SkateState.AIR, SkateState.BAIL))
        assertTrue(SkateBailCrater.entered(SkateState.MANUAL, SkateState.BAIL))
        assertFalse(SkateBailCrater.entered(SkateState.BAIL, SkateState.BAIL), "not every frame of it")
        assertFalse(SkateBailCrater.entered(null, SkateState.BAIL), "not the first frame seen (a scene loaded mid-bail)")
        assertFalse(SkateBailCrater.entered(SkateState.AIR, SkateState.IDLE))

        val c = TrailWriterComponent()
        SkateBailCrater.queue(c, Vector3f(), Vector3f(0f, 0f, 1f), Vector3f(0f, -0.1f, 0.1f))
        val still = c.pending.single()
        assertEquals(0f, still.bx, 1e-5f)
        assertTrue(still.bz > 0f, "too slow to have a heading: along the facing")
    }
}
