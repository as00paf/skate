package com.pafoid.skate.editor.terrain

import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.BiomePresets
import com.pafoid.skate.engine.terrain.ScatterRule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

/** EDT-96 (REN-37): a new scatter rule gets an id no other rule of the terrain uses; duplicates are found. */
class TerrainScatterIdTest {
    private fun biome(vararg ids: String) = Biome(scatter = ids.map { ScatterRule(id = it) })

    @Test
    fun NewScatterId_IsUnusedAcrossEveryBiome() {
        val biomes = BiomePresets.defaults() + biome("a", "b")
        val used = TerrainInspectorEdits.scatterIds(biomes).toSet()
        repeat(200) {
            val id = TerrainInspectorEdits.newScatterId(biomes)
            assertTrue(id.startsWith(TerrainInspectorEdits.SCATTER_ID_PREFIX), id)
            assertTrue(id !in used, id)
        }
    }

    @Test
    fun NewScatterId_DrawsAgain_WhenTheRandomIdIsTaken() {
        val taken = TerrainInspectorEdits.newScatterId(emptyList(), Random(7))
        // The same seed draws the taken id first, in another biome: the next draw is used instead
        val id = TerrainInspectorEdits.newScatterId(listOf(biome(), biome(taken)), Random(7))
        assertNotEquals(taken, id)
    }

    @Test
    fun NewScatterRule_AfterARemove_DoesNotReuseTheRemovedId() {
        // Counting ("rule<n>") gave a removed rule's id, and so its seed and remembered items, to the next rule added
        val first = TerrainInspectorEdits.newScatterRule(listOf(biome("x")))
        val afterRemove = TerrainInspectorEdits.newScatterRule(listOf(biome("x")))
        assertNotEquals(first.id, afterRemove.id)
        assertEquals(ScatterRule().copy(id = first.id), first)
    }

    @Test
    fun DuplicateScatterIds_AreTheIdsOfMoreThanOneRule_InAnyBiome() {
        val biomes = listOf(biome("rocks", "grass"), biome("rocks"), biome("trees", "trees"))
        assertEquals(setOf("rocks", "trees"), TerrainInspectorEdits.duplicateScatterIds(biomes))
        assertEquals(emptySet<String>(), TerrainInspectorEdits.duplicateScatterIds(BiomePresets.defaults()))
    }
}
