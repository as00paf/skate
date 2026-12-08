package com.pafoid.skate.game.samples

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.ShoreMask
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.environment.OceanMask
import com.pafoid.skate.engine.environment.OceanRuntime
import com.pafoid.skate.engine.environment.WaterWaves
import com.pafoid.skate.engine.environment.WindCycle
import com.pafoid.skate.engine.getComponent
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * TLG-53 (REN-39): the Feature Showcase's sea, `[Terrain] Sea`, surrounds the 96 m island with an Auto shore: the
 * island's edge is flooded and its pad stays dry, and even the storm's waves stay under the floor's top.
 */
class FeatureShowcaseOceanTest {
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any()) } returns `3dModel`(mesh = listOf(), skeleton = Skeleton(Bone(0, "root"), 1))
        every { it.loadAnimationSync(any()) } returns Animation("idle", emptyList(), 1f, "idle.fbx")
        every { it.getTexture(any()) } returns Texture()
    }
    private val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets }
    private val scene = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), PrefabsGenerator(engine).apply { projectAssetsDir = "P\\Assets\\" })

    private val oceanObject get() = scene.findFirstByName(FeatureShowcase.OCEAN)!!
    private val ocean get() = oceanObject.getComponent<OceanComponent>()!!
    private val islandObject get() = scene.findFirstByName(FeatureShowcase.ISLAND)!!
    private val island get() = islandObject.getComponent<TerrainComponent>()!!

    /** The island built and placed, and the sea's mask built from it as in Play. */
    private val mask: OceanMask by lazy {
        island.runtime.ensureBuilt(island.key(1L), parallel = true)
        assertNotNull(island.runtime.heightField, "the island is built")
        TransformSystem().also { it.init(scene) }.update(0f)
        val shore = OceanRuntime.findTerrain(scene)
        assertSame(islandObject, shore, "the shore follows the island, the largest terrain")
        ocean.runtime.refresh(ocean, shore, scene.getComponent<EnvironmentComponent>(), executor = Runnable::run)
        ocean.runtime.awaitMask() ?: error("no shore mask: the sea would cover the island")
    }

    /** Island-local ground height. */
    private fun ground(x: Float, z: Float) = island.runtime.heightField!!.heightAt(x, z)
    private fun isSea(localX: Float, localZ: Float) =
        mask.isSea(FeatureShowcase.ISLAND_CENTER.x + localX, FeatureShowcase.ISLAND_CENTER.z + localZ)

    @Test
    fun `the showcase has one sea with an Auto shore below the floor`() {
        assertSame(ocean, OceanRuntime.find(scene), "it is the scene's ocean")
        assertEquals(ShoreMask.AUTO, ocean.shoreMask)
        assertEquals(FeatureShowcase.OCEAN_SEA_LEVEL, ocean.seaLevel)
        assertTrue(ocean.windDrivenWaves, "the Cycle wind button roughens the sea")
        val floorTop = FeatureShowcase.FLOOR_CENTER.y + FeatureShowcase.FLOOR_HALF.y
        assertEquals(0f, floorTop)
        assertTrue(ocean.seaLevel < floorTop - 0.5f, "the floor stands above the water like a pier")
    }

    @Test
    fun `even the storm's highest crest stays under the floor's top`() {
        val env = scene.getComponent<EnvironmentComponent>()!!
        WindCycle.apply(env, WindCycle.Step.STORM)
        val waves = WaterWaves().configure(ocean.waves, ocean.windDrivenWaves, env.windSpeed, env.windDirection)
        val highest = (0 until waves.count).sumOf { waves.amplitude[it].toDouble() }.toFloat()
        assertTrue(highest > 0.3f, "the storm makes waves: $highest m")
        val floorTop = FeatureShowcase.FLOOR_CENTER.y + FeatureShowcase.FLOOR_HALF.y
        assertTrue(ocean.seaLevel + highest <= floorTop - FeatureShowcase.OCEAN_CLEARANCE,
            "storm crest ${ocean.seaLevel + highest} m reaches the floor's top")
        val calm = WaterWaves().configure(ocean.waves, ocean.windDrivenWaves, WindCycle.Step.CALM.speed, 0f)
        assertTrue((0 until calm.count).sumOf { calm.amplitude[it].toDouble() } < highest, "calm waves are smaller")
    }

    @Test
    fun `the island's pad and ramp are dry and its edge is flooded`() {
        assertFalse(isSea(FeatureShowcase.ISLAND_PAD_X, FeatureShowcase.ISLAND_PAD_Z), "the ramp's pad is dry")
        assertFalse(isSea(0f, 0f), "the island's middle is dry")
        val edge = island.effectiveSize() / 2f
        listOf(edge to 0f, -edge to 0f, 0f to edge, 0f to -edge).forEach { (x, z) ->
            assertTrue(ground(x, z) < ocean.seaLevel, "the island's edge at ($x, $z) is under the sea level: ${ground(x, z)}")
            assertTrue(isSea(x, z), "the island's edge at ($x, $z) is sea")
        }
    }

    @Test
    fun `a rerolled island gets a new shore, its pad still dry and its edge still sea`() {
        val before = mask
        island.seedOffset++
        island.runtime.ensureBuilt(island.key(1L), parallel = true)
        ocean.runtime.refresh(ocean, islandObject, scene.getComponent<EnvironmentComponent>(), executor = Runnable::run)
        val after = ocean.runtime.awaitMask()!!
        assertTrue(after !== before, "the reroll rebuilt the shore mask")
        fun sea(m: OceanMask, x: Float, z: Float) = m.isSea(FeatureShowcase.ISLAND_CENTER.x + x, FeatureShowcase.ISLAND_CENTER.z + z)
        assertFalse(sea(after, FeatureShowcase.ISLAND_PAD_X, FeatureShowcase.ISLAND_PAD_Z), "the pad stays dry")
        val edge = island.effectiveSize() / 2f
        assertTrue(sea(after, edge, 0f) && sea(after, -edge, 0f) && sea(after, 0f, edge) && sea(after, 0f, -edge), "the edges stay sea")
    }

    @Test
    fun `walking out from the island's middle reaches a coast, with sea past it and dry land before it`() {
        val half = island.effectiveSize() / 2f
        val step = mask.spacing
        listOf(1f to 0f, -1f to 0f, 0f to 1f, 0f to -1f).forEach { (dx, dz) ->
            var d = 0f
            while (!isSea(dx * d, dz * d)) {
                d += step / 4f
                assertTrue(d <= half + step, "no coast toward ($dx, $dz)")
            }
            assertTrue(d > step, "the coast toward ($dx, $dz) is inside the island, at $d m")
            assertTrue(isSea(dx * (d + step), dz * (d + step)), "past the coast toward ($dx, $dz) is sea")
            assertFalse(isSea(dx * (d - step), dz * (d - step)), "before the coast toward ($dx, $dz) is dry")
        }
    }
}
