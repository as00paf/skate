package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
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
import com.pafoid.skate.engine.getComponent
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector2f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * TLG-52 (REN-39): the *Big Island* sample has a sea at level 0 whose Auto shore mask follows the island: the open sea
 * around it, a shoreline on every side, and dry ground inland, from the same mask the renderer and physics use.
 */
class BigIslandOceanTest {

    private val scene: Scene by lazy {
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.loadModel(any()) } answers { `3dModel`(firstArg(), skeleton = Skeleton(Bone(0, "root"), 1)) }
            every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
        }
        val prefabs = PrefabsGenerator(mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets })
            .apply { projectAssetsDir = "P\\Assets\\" }
        BigIslandTemplate.island(prefabs)
    }
    private val terrain get() = scene.children.single { it.name == BigIslandTemplate.TERRAIN }.getComponent<TerrainComponent>()!!
    private val ocean get() = scene.children.single { it.name == BigIslandTemplate.OCEAN }.getComponent<OceanComponent>()!!

    /** The island built (its overview), placed, and the sea's mask built from it as in Play. */
    private val mask: OceanMask by lazy {
        terrain.runtime.ensureBuilt(terrain.key(1L), parallel = true)
        assertNotNull(terrain.runtime.awaitOverview())
        TransformSystem().also { it.init(scene) }.update(0f)
        val island = OceanRuntime.findTerrain(scene)
        assertSame(scene.children.single { it.name == BigIslandTemplate.TERRAIN }, island, "the shore follows the island")
        ocean.runtime.refresh(ocean, island, scene.getComponent<EnvironmentComponent>(), executor = Runnable::run)
        ocean.runtime.awaitMask() ?: error("no shore mask: the sea would cover the island")
    }

    private fun height(x: Float, z: Float) = terrain.runtime.overview!!.heightAt(x, z)

    @Test
    fun `the island has one ocean at sea level 0 with an Auto shore`() {
        assertEquals(BigIslandTemplate.SEA_LEVEL, ocean.seaLevel)
        assertEquals(0f, ocean.seaLevel)
        assertEquals(ShoreMask.AUTO, ocean.shoreMask)
        assertSame(ocean, OceanRuntime.find(scene), "it is the scene's ocean")
        assertEquals(1, scene.children.count { it.getComponent<OceanComponent>() != null })
    }

    @Test
    fun `the plateau and the park are dry, and the open sea starts past the island`() {
        assertFalse(mask.isSea(BigIslandTemplate.PLATEAU_X, BigIslandTemplate.PLATEAU_Z), "the plateau is dry")
        BigIslandTemplate.PARK.forEach { (type, x, z) ->
            assertFalse(mask.isSea(BigIslandTemplate.PLATEAU_X + x, BigIslandTemplate.PLATEAU_Z + z), "$type is dry")
        }
        val past = terrain.effectiveSize() / 2f + 100f
        assertTrue(mask.isSea(past, past) && mask.isSea(-past, 0f), "open sea beyond the island")
        assertTrue(mask.isSea(-terrain.effectiveSize() / 2f + 4f, -terrain.effectiveSize() / 2f + 4f), "the island's corner is sea")
    }

    @Test
    fun `walking out from the plateau in each direction reaches a shore, sea below level 0 past it and dry land before it`() {
        val half = terrain.effectiveSize() / 2f
        val step = mask.spacing
        listOf(Vector2f(1f, 0f), Vector2f(-1f, 0f), Vector2f(0f, 1f), Vector2f(0f, -1f)).forEach { dir ->
            var d = 0f
            fun x() = BigIslandTemplate.PLATEAU_X + dir.x * d
            fun z() = BigIslandTemplate.PLATEAU_Z + dir.y * d
            while (!mask.isSea(x(), z())) {
                d += step
                assertTrue(kotlin.math.abs(x()) <= half + step && kotlin.math.abs(z()) <= half + step, "no shore toward $dir")
            }
            val coast = Vector2f(x(), z())
            assertTrue(height(coast.x, coast.y) < ocean.seaLevel + 0.5f, "the coastal water at $coast is over low ground: ${height(coast.x, coast.y)}")
            d += 3 * step
            assertTrue(mask.isSea(x(), z()), "further out from $coast is sea too")
            d -= 4 * step + 5 * step
            // Dry even where the ground dips below sea level behind the beach (west of the plateau, -3.5 m): the Auto
            // mask floods only low ground connected to the open sea.
            assertFalse(mask.isSea(x(), z()), "inland of $coast is dry (ground ${height(x(), z())})")
        }
        assertTrue(height(BigIslandTemplate.PLATEAU_X, BigIslandTemplate.PLATEAU_Z) > ocean.seaLevel, "the plateau is above the sea")
    }

    @Test
    fun `the sea floods only ground below sea level`() {
        var sea = 0
        for (j in 0 until mask.side) for (i in 0 until mask.side) {
            if (!mask.isSeaCell(i, j)) continue
            sea++
            assertTrue(mask.depthCell(i, j) > 0f, "sea cell ($i, $j) over dry ground: depth ${mask.depthCell(i, j)}")
        }
        val cells = mask.side * mask.side
        assertTrue(sea in 1 until cells, "both sea and land on the island grid: $sea of $cells sea cells")
    }
}
