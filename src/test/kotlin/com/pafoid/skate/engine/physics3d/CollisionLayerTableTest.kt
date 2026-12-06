package com.pafoid.skate.engine.physics3d

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-30: collision layer names and the layer-vs-layer matrix. */
class CollisionLayerTableTest {

    @Test
    fun defaultTable_EveryPairCollides_AndMasksAreUnchanged() {
        val table = CollisionLayerTable()
        assertTrue(table.collides(0, 31))
        assertEquals(ALL_LAYERS, table.maskFor(0b10))
        assertEquals(0b1010, table.effectiveMask(0b10, 0b1010))
    }

    @Test
    fun withPair_IsSymmetric_AndReenablingRestoresTheDefault() {
        val off = CollisionLayerTable().withPair(2, 5, false)
        assertFalse(off.collides(2, 5))
        assertFalse(off.collides(5, 2))
        assertTrue(off.collides(2, 2))
        assertTrue(off.collides(5, 0))

        assertEquals(CollisionLayerTable(), off.withPair(5, 2, true))
    }

    @Test
    fun effectiveMask_NarrowsTheBodyMaskByItsLayersRows() {
        val table = CollisionLayerTable().withPair(0, 1, false).withPair(0, 2, false)
        // Body on layer 0 with mask "everything": loses layers 1 and 2
        assertEquals(ALL_LAYERS and 0b110.inv(), table.effectiveMask(0b1, ALL_LAYERS))
        // Body on layers 0 and 1: layer 1's row still allows layer 0... and 1 and 2
        assertEquals(ALL_LAYERS, table.maskFor(0b11))
        // The body's own mask is never widened
        assertEquals(0b1000, table.effectiveMask(0b1, 0b1010))
    }

    @Test
    fun effectiveMask_NoLayerBit_CollidesWithNothing() {
        assertEquals(0, CollisionLayerTable().withPair(0, 1, false).effectiveMask(0, ALL_LAYERS))
    }

    @Test
    fun withName_NamesTrimsAndClears() {
        val named = CollisionLayerTable().withName(3, "  Player ")
        assertEquals("Player", named.nameOf(3))
        assertNull(named.nameOf(2))
        assertEquals(CollisionLayerTable(), named.withName(3, " "))
    }

    @Test
    fun shownLayers_AreLayerZeroAndTheNamedOnes() {
        val table = CollisionLayerTable().withName(4, "Board").withName(2, "Player")
        assertEquals(listOf(0, 2, 4), table.shownLayers())
        assertEquals(1, table.firstUnnamed())
    }

    @Test
    fun pickerLayers_ListUnnamedSetLayers_ButNotAllOfThemForEverything() {
        val table = CollisionLayerTable().withName(2, "Player")
        assertEquals(listOf(0, 2), table.pickerLayers(ALL_LAYERS))
        assertEquals(listOf(0, 2, 7), table.pickerLayers(1 shl 7))
        assertEquals(listOf(0, 2), table.pickerLayers(0))
    }

    @Test
    fun firstUnnamed_AllNamed_IsNull() {
        val table = (1 until CollisionLayers.COUNT).fold(CollisionLayerTable()) { t, l -> t.withName(l, "L$l") }
        assertNull(table.firstUnnamed())
    }

    @Test
    fun layerOutOfRange_Throws() {
        assertThrows(IllegalArgumentException::class.java) { CollisionLayerTable().withPair(0, 32, false) }
        assertThrows(IllegalArgumentException::class.java) { CollisionLayerTable().nameOf(-1) }
    }

    @Test
    fun serialization_RoundTrips() {
        val table = CollisionLayerTable().withName(1, "Player").withPair(1, 3, false)
        val json = Json.encodeToString(CollisionLayerTable.serializer(), table)
        assertEquals(table, Json.decodeFromString(CollisionLayerTable.serializer(), json))
    }
}
