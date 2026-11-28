package com.pafoid.skate.engine.physics3d

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** PHY-36: bit operations behind the collision layer/mask inspector widget. */
class CollisionLayersTest {

    private fun summary(mask: Int) = CollisionLayers.summary(mask, { "L$it" }, "All", "None", { "$it layers" })

    @Test
    fun With_SetsAndClearsOneBit() {
        val m = CollisionLayers.with(CollisionLayers.NONE, 3, true)
        assertEquals(8, m)
        assertTrue(CollisionLayers.contains(m, 3))
        assertFalse(CollisionLayers.contains(m, 2))
        assertEquals(CollisionLayers.NONE, CollisionLayers.with(m, 3, false))
    }

    @Test
    fun With_HighestLayerUsesTheSignBit() {
        val m = CollisionLayers.with(0, 31, true)
        assertEquals(Int.MIN_VALUE, m)
        assertEquals(ALL_LAYERS, (0 until 31).fold(m) { acc, l -> CollisionLayers.with(acc, l, true) })
        assertFalse(CollisionLayers.contains(CollisionLayers.with(ALL_LAYERS, 31, false), 31))
    }

    @Test
    fun Layers_ListsSetBitsLowestFirst() {
        assertEquals(listOf(0, 4, 31), CollisionLayers.layers(1 or 16 or Int.MIN_VALUE))
        assertEquals(32, CollisionLayers.layers(ALL_LAYERS).size)
    }

    @Test
    fun Summary_NamesEverythingNothingFewOrCount() {
        assertEquals("All", summary(ALL_LAYERS))
        assertEquals("None", summary(0))
        assertEquals("L0", summary(1))
        assertEquals("L0, L1, L5", summary(1 or 2 or 32))
        assertEquals("4 layers", summary(15))
    }

    @Test
    fun OutOfRangeLayer_Throws() {
        assertThrows<IllegalArgumentException> { CollisionLayers.with(0, 32, true) }
        assertThrows<IllegalArgumentException> { CollisionLayers.contains(0, -1) }
    }
}
