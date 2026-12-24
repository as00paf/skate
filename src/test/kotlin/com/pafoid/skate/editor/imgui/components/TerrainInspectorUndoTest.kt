package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainLayer
import com.pafoid.skate.engine.terrain.BiomeSource
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.TerrainStep
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TerrainInspectorUndoTest {
    private var clock = 0L
    private val tracker = InspectorEditTracker { clock }

    @Test
    fun RecipeLayersBiomesAndClimate_EditedInTheInspector_UndoAndRedo() {
        val terrain = TerrainComponent()
        val recipe = terrain.recipe
        val layers = terrain.layers.toList()
        val biomes = terrain.biomes.toList()
        val climate = terrain.climate

        tracker.track(terrain) {
            terrain.recipe = TerrainPreset.MOUNTAINS.recipe()
            terrain.layers.add(TerrainLayer(material = "moss.skmat"))
            terrain.biomes.removeAt(0)
            terrain.climate = climate.copy(lapseRate = 0.5f)
            terrain.biomeSource = BiomeSource.PAINTED
        }
        val edit = tracker.settle(anyItemActive = false).single()
        assertEquals(setOf("recipe", "layers", "biomes", "climate", "biomeSource"), edit.changes.keys.map { it.name }.toSet())

        val command = EditComponentFieldsCommand(terrain, edit.changes)
        command.undo()
        assertEquals(recipe, terrain.recipe)
        assertEquals(layers, terrain.layers)
        assertEquals(biomes, terrain.biomes)
        assertEquals(climate, terrain.climate)
        assertEquals(BiomeSource.PROCEDURAL, terrain.biomeSource)

        command.execute()
        assertEquals(TerrainPreset.MOUNTAINS.recipe(), terrain.recipe)
        assertEquals("moss.skmat", terrain.layers.last().material)
        assertEquals(biomes.drop(1), terrain.biomes)
        assertEquals(0.5f, terrain.climate.lapseRate)
    }

    @Test
    fun StepEditedOverSeveralFrames_IsOneEdit() {
        val terrain = TerrainComponent()
        val before = terrain.recipe
        fun amplitude(a: Float) {
            val steps = terrain.recipe.steps.map { if (it is TerrainStep.Noise) it.copy(amplitude = a) else it }
            terrain.recipe = terrain.recipe.copy(steps = steps)
        }
        tracker.track(terrain) { amplitude(0.4f) }
        assertTrue(tracker.settle(anyItemActive = true).isEmpty(), "still dragging")
        tracker.track(terrain) { amplitude(0.5f) }

        val change = tracker.settle(anyItemActive = false).single().changes.entries.single()
        assertEquals("recipe", change.key.name)
        EditComponentFieldsCommand(terrain, mapOf(change.key to change.value)).undo()
        assertEquals(before, terrain.recipe)
    }
}
