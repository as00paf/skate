package com.pafoid.skate.engine.environment

import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.ShoreMask
import com.pafoid.skate.engine.terrain.TerrainLayout
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.max

/** REN-39 (REN-29 task 19, §6.7): the ocean floods only terrain connected to open water (human, §15). */
class OceanMaskTest {
    /**
     * A 9 × 9 island at 1 m spacing from (0, 0): ground 5 m high inside a ring 2 cells from the border, a basin at −3 m
     * in its middle (cells 4, 4), and −2 m sea around it.
     */
    private fun island(i: Int, j: Int): Float {
        val ring = minOf(i, j, 8 - i, 8 - j)
        return when {
            ring < 2 -> -2f
            i == 4 && j == 4 -> -3f
            else -> 5f
        }
    }

    private val mask = OceanMask.build(0f, 0f, 1f, 9, 0f, ::island)

    @Test
    fun floodsFromTheBorder_AndLeavesInlandBasinsDry() {
        assertTrue(mask.isSeaCell(0, 0) && mask.isSeaCell(1, 7))
        assertFalse(mask.isSeaCell(3, 3), "land")
        assertFalse(mask.isSeaCell(4, 4), "a basin below sea level, not connected to the sea, stays dry")
        assertEquals(3f, mask.depthCell(4, 4), "it still has a depth (sea level − ground)")
    }

    @Test
    fun aChannelToTheSea_FloodsTheBasin() {
        val channel = OceanMask.build(0f, 0f, 1f, 9, 0f) { i, j -> if (i == 4 && j <= 4) -1f else island(i, j) }
        assertTrue(channel.isSeaCell(4, 4))
        assertTrue(channel.isSeaCell(4, 2))
        assertFalse(channel.isSeaCell(3, 3))
    }

    @Test
    fun diagonalTouches_DoNotConnect() {
        // Sea border everywhere, one interior wet cell touching the sea only by a corner
        val m = OceanMask.build(0f, 0f, 1f, 5, 0f) { i, j -> if (i == 0 || j == 0 || (i == 1 && j == 1)) -1f else 1f }
        assertTrue(m.isSeaCell(0, 0))
        assertTrue(m.isSeaCell(1, 1), "edge-connected to (0, 1)")
        val diagonal = OceanMask.build(0f, 0f, 1f, 5, 0f) { i, j -> if (i == 0 || (i == 2 && j == 2) || (i == 1 && j == 1)) -1f else 1f }
        assertTrue(diagonal.isSeaCell(1, 1))
        assertFalse(diagonal.isSeaCell(2, 2), "only diagonal to (1, 1)")
    }

    @Test
    fun worldQueries_NearestCellInside_SeaOutside() {
        val m = OceanMask.build(-4f, -4f, 1f, 9, 0f, ::island) // centred on the origin
        assertFalse(m.isSea(0.3f, -0.4f), "the basin")
        assertFalse(m.isSea(-1f, 0f), "land")
        assertTrue(m.isSea(-3.6f, 0f), "coastal sea")
        assertTrue(m.isSea(100f, 0f) && m.isSea(0f, -100f), "open sea beyond the terrain")
        assertEquals(Float.POSITIVE_INFINITY, m.depthAt(100f, 0f))
        assertEquals(2f, m.depthAt(-4f, -4f), 1e-5f)
        assertEquals(-1.5f, m.depthAt(-2.5f, 0f), 1e-5f, "bilinear between −2 m sea (depth 2) and 5 m land (depth −5)")
    }

    @Test
    fun texels_ZeroOnLand_ShoalingFactorOnSea() {
        val t = mask.texels(shoalingDepth = 4f)
        assertEquals(0, t[4 * 9 + 4].toInt() and 255, "dry basin")
        assertEquals(0, t[3 * 9 + 3].toInt() and 255, "land")
        assertEquals(128 + (127 * 0.5f).toInt(), t[0].toInt() and 255, "2 m deep of 4: half")
        val deep = OceanMask.build(0f, 0f, 1f, 3, 0f) { _, _ -> -50f }.texels(4f)
        assertEquals(255, deep[0].toInt() and 255)
        assertTrue(deep.all { (it.toInt() and 255) >= 128 }, "the shoreline (64) lies between land and sea")
    }

    @Test
    fun buildMask_PlacesTheGridOnTheTerrain() {
        val layout = TerrainLayout(64f, 1f, 16) // 64 m, centred on the terrain object
        val m = OceanRuntime.buildMask(layout, null, { x, z -> if (max(kotlin.math.abs(x), kotlin.math.abs(z)) < 20f) 10f else -5f }, 100f, 2f, -50f, 0f)
        assertEquals(8f, m.spacing, "the overview's 8 m spacing")
        assertEquals(68f, m.originX); assertEquals(-82f, m.originZ)
        assertEquals(9, m.side)
        assertFalse(m.isSea(100f, -50f), "the island top at the terrain's centre")
        assertTrue(m.isSea(70f, -80f), "−5 m + 2 m: still under the sea")
        assertEquals(3f, m.depthCell(0, 0), 1e-5f, "sea level − (terrain y + height)")
    }

    @Test
    fun runtime_WithoutTerrain_TheSeaIsEverywhere() {
        val ocean = OceanComponent(seaLevel = 3f, windDrivenWaves = false)
        ocean.runtime.refresh(ocean, null, null, executor = Runnable::run)
        assertNull(ocean.runtime.awaitMask())
        assertEquals(3f + ocean.runtime.waves.heightAt(5f, 7f, 1.5f), ocean.runtime.surfaceY(5f, 7f, 1.5f), 1e-6f)
        assertEquals(4, ocean.runtime.waves.count)
        val none = OceanComponent(shoreMask = ShoreMask.NONE)
        none.runtime.refresh(none, null, null, executor = Runnable::run)
        assertTrue(none.runtime.surfaceY(0f, 0f, 0f).isFinite())
    }
}
