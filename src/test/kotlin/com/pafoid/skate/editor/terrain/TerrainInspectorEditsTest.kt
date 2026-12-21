package com.pafoid.skate.editor.terrain

import com.pafoid.skate.editor.terrain.TerrainInspectorEdits.StepKind
import com.pafoid.skate.engine.ecs.components.TERRAIN_MAX_LAYERS
import com.pafoid.skate.engine.ecs.components.TerrainLayer
import com.pafoid.skate.engine.procedural.NoiseSettings
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.BiomeClimate
import com.pafoid.skate.engine.terrain.CurvePoint
import com.pafoid.skate.engine.terrain.LayerRule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties

class TerrainInspectorEditsTest {
    private val sand = TerrainLayer(material = "sand.skmat")
    private val grass = TerrainLayer(material = "grass.skmat")
    private val rock = TerrainLayer(material = "rock.skmat")

    private fun biome(vararg layers: Int) = Biome(layerRules = layers.map { LayerRule(layer = it) })

    @Test
    fun RemoveAndSwap_OutOfRange_LeaveTheListUnchanged() {
        val list = listOf(1, 2, 3)
        assertSame(list, TerrainInspectorEdits.remove(list, 3))
        assertSame(list, TerrainInspectorEdits.swap(list, 0, 3))
        assertSame(list, TerrainInspectorEdits.swap(list, 1, 1))
        assertEquals(listOf(1, 3), TerrainInspectorEdits.remove(list, 1))
        assertEquals(listOf(2, 1, 3), TerrainInspectorEdits.swap(list, 0, 1))
    }

    @Test
    fun RemoveLayer_ShiftsLaterRuleIndices_AndSendsRulesOfTheRemovedLayerToTheFirst() {
        val (layers, biomes) = TerrainInspectorEdits.removeLayer(listOf(sand, grass, rock), listOf(biome(0, 1, 2)), 1)

        assertEquals(listOf(sand, rock), layers)
        assertEquals(listOf(0, 0, 1), biomes.single().layerRules.map { it.layer })
    }

    @Test
    fun SwapLayers_RulesFollowTheirLayer() {
        val (layers, biomes) = TerrainInspectorEdits.swapLayers(listOf(sand, grass, rock), listOf(biome(0, 2), biome(1)), 0, 2)

        assertEquals(listOf(rock, grass, sand), layers)
        assertEquals(listOf(2, 0), biomes[0].layerRules.map { it.layer })
        assertEquals(listOf(1), biomes[1].layerRules.map { it.layer })
    }

    @Test
    fun CanAddLayer_StopsAtTheShaderLimit() {
        assertTrue(TerrainInspectorEdits.canAddLayer(List(TERRAIN_MAX_LAYERS - 1) { sand }))
        assertFalse(TerrainInspectorEdits.canAddLayer(List(TERRAIN_MAX_LAYERS) { sand }))
    }

    @Test
    fun RemoveAndSwapBiome_RemapTheClimateGrid() {
        val biomes = listOf(Biome("a"), Biome("b"), Biome("c"))
        val climate = BiomeClimate(gridSize = 2, grid = listOf(0, 1, 2, 2))

        val (removed, afterRemove) = TerrainInspectorEdits.removeBiome(biomes, climate, 1)
        assertEquals(listOf("a", "c"), removed.map { it.name })
        assertEquals(listOf(0, 0, 1, 1), afterRemove.grid)

        val (swapped, afterSwap) = TerrainInspectorEdits.swapBiomes(biomes, climate, 0, 2)
        assertEquals(listOf("c", "b", "a"), swapped.map { it.name })
        assertEquals(listOf(2, 1, 0, 0), afterSwap.grid)
    }

    @Test
    fun ResizeGrid_KeepsSharedCells_NewCellsStartAtZero() {
        val climate = BiomeClimate(gridSize = 2, grid = listOf(1, 2, 3, 4))

        val bigger = TerrainInspectorEdits.resizeGrid(climate, 3)
        assertEquals(3, bigger.gridSize)
        assertEquals(listOf(1, 2, 0, 3, 4, 0, 0, 0, 0), bigger.grid)

        val smaller = TerrainInspectorEdits.resizeGrid(bigger, 1)
        assertEquals(listOf(1), smaller.grid)
        assertEquals(TerrainRanges.GRID_SIZE.max.toInt(), TerrainInspectorEdits.resizeGrid(climate, 99).gridSize)
    }

    @Test
    fun SetGridCell_PadsAShortGrid() {
        val climate = BiomeClimate(gridSize = 2, grid = listOf(1))
        val out = TerrainInspectorEdits.setGridCell(climate, 1, 1, 2)
        assertEquals(listOf(1, 0, 0, 2), out.grid)
        assertEquals(0, TerrainInspectorEdits.gridCell(climate, 1, 0))
        assertEquals(listOf(0, 1), TerrainInspectorEdits.clampGrid(BiomeClimate(gridSize = 1, grid = listOf(5, 1)), 2).grid)
    }

    @Test
    fun MoveCurvePoint_StaysBetweenItsNeighbours() {
        val points = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.2f), CurvePoint(1f, 1f))

        assertEquals(CurvePoint(1f, 0.4f), TerrainInspectorEdits.moveCurvePoint(points, 1, 3f, 0.4f)[1])
        assertEquals(CurvePoint(0f, 0.2f), TerrainInspectorEdits.moveCurvePoint(points, 1, -1f, 0.2f)[1])
        assertEquals(CurvePoint(-2f, -2f), TerrainInspectorEdits.moveCurvePoint(points, 0, -9f, -9f)[0])
    }

    @Test
    fun AddCurvePoint_InsertsHalfwayBeforeTheLast_AndACurveKeepsTwoPoints() {
        val points = listOf(CurvePoint(0f, 0f), CurvePoint(1f, 1f))
        assertEquals(listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.5f), CurvePoint(1f, 1f)), TerrainInspectorEdits.addCurvePoint(points))
        assertFalse(TerrainInspectorEdits.canRemoveCurvePoint(points))
        assertTrue(TerrainInspectorEdits.canRemoveCurvePoint(TerrainInspectorEdits.addCurvePoint(points)))
    }

    @Test
    fun NewStep_OfEveryKind_IsThatKind() {
        StepKind.entries.forEach { assertEquals(it, TerrainInspectorEdits.kindOf(TerrainInspectorEdits.newStep(it))) }
    }

    @Test
    fun Ranges_AreBoundedAndStepped_AndOctavesMatchTheGenerator() {
        val ranges = TerrainRanges::class.java.declaredFields.filter { it.type == com.pafoid.skate.editor.imgui.components.FieldRange::class.java }
            .onEach { it.isAccessible = true }.associate { it.name to it.get(TerrainRanges) as com.pafoid.skate.editor.imgui.components.FieldRange }
        assertTrue(ranges.size > 30, "ranges found: ${ranges.keys}")
        ranges.forEach { (name, r) ->
            assertTrue(r.bounded && r.min < r.max && r.step > 0.0, "$name: ${r.min}..${r.max} step ${r.step}")
        }
        assertEquals(1.0, TerrainRanges.OCTAVES.min)
        assertEquals(NoiseSettings.MAX_OCTAVES.toDouble(), TerrainRanges.OCTAVES.max)
        assertTrue(TerrainRanges.FREQUENCY.min > 0.0, "a frequency of 0 makes the noise flat")
    }

    @Test
    fun AtLeastAndAtMost_NarrowARange_ForMinMaxPairs() {
        assertEquals(30.0, TerrainRanges.atLeast(TerrainRanges.SLOPE, 30f).min)
        assertEquals(90.0, TerrainRanges.atLeast(TerrainRanges.SLOPE, 30f).max)
        assertEquals(30.0, TerrainRanges.atMost(TerrainRanges.SLOPE, 30f).max)
        assertEquals(0.0, TerrainRanges.atLeast(TerrainRanges.SLOPE, -5f).min)
    }

    @Test
    fun Rgb_PadsAShortDebugColor() {
        assertEquals(listOf(0.5f, 0f, 0f), TerrainInspectorEdits.rgb(listOf(0.5f)).toList())
    }

    @Test
    fun TerrainHelp_EveryStepKindAndStampField_HasEnglishAndFrenchText() {
        val stampFields = listOf(
            "footprint", "mode", "x", "y", "z", "yaw", "width", "depth", "radius", "falloff", "priority", "prefabGuid",
        )
        val keys = StepKind.entries.map { "step.help.$it" } + listOf("recipe.help", "stamps.help") +
            stampFields.flatMap { listOf("stamp.$it", "stamp.$it.tooltip") }
        for (suffix in listOf("", "_fr")) {
            val file = File("src/main/resources/editor/strings/components$suffix.properties")
            val props = Properties().apply { file.reader(Charsets.UTF_8).use(::load) }
            val missing = keys.filter { props.getProperty("component.TerrainComponent.$it").isNullOrBlank() }
            assertEquals(emptyList<String>(), missing, suffix)
        }
    }
}
