package com.pafoid.skate.editor.terrain

import com.pafoid.skate.editor.imgui.components.FieldRange
import com.pafoid.skate.engine.ecs.components.TERRAIN_MAX_LAYERS
import com.pafoid.skate.engine.ecs.components.TerrainLayer
import com.pafoid.skate.engine.procedural.NoiseSettings
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.BiomeClimate
import com.pafoid.skate.engine.terrain.CurvePoint
import com.pafoid.skate.engine.terrain.LayerRule
import com.pafoid.skate.engine.terrain.ScatterRule
import com.pafoid.skate.engine.terrain.TerrainStep

/**
 * Pure edits behind the terrain inspector (REN-51): list add / remove / reorder of immutable terrain data, and the
 * index remaps that keep references valid (layer rules point at layers, the climate grid at biomes). Free of ImGui so
 * it can be tested; the inspector writes the results into the component and the inspector edit tracker makes each
 * gesture one undo step.
 */
object TerrainInspectorEdits {

    /** [list] without item [index] (unchanged when out of range). */
    fun <T> remove(list: List<T>, index: Int): List<T> = if (index !in list.indices) list else list.filterIndexed { i, _ -> i != index }

    /** [list] with items [a] and [b] swapped (unchanged when either is out of range). */
    fun <T> swap(list: List<T>, a: Int, b: Int): List<T> {
        if (a !in list.indices || b !in list.indices || a == b) return list
        return list.toMutableList().also { java.util.Collections.swap(it, a, b) }
    }

    /** [list] with item [index] replaced by [value]. */
    fun <T> set(list: List<T>, index: Int, value: T): List<T> = if (index !in list.indices) list else list.toMutableList().also { it[index] = value }

    /** Where index [old] goes once item [removed] is gone: later items shift down, the removed one falls back to 0. */
    fun afterRemove(old: Int, removed: Int): Int = when {
        old < removed -> old
        old == removed -> 0
        else -> old - 1
    }

    /** Where index [old] goes once items [a] and [b] are swapped. */
    fun afterSwap(old: Int, a: Int, b: Int): Int = when (old) {
        a -> b
        b -> a
        else -> old
    }

    private fun remapRules(biomes: List<Biome>, map: (Int) -> Int): List<Biome> =
        biomes.map { b -> b.copy(layerRules = b.layerRules.map { it.copy(layer = map(it.layer)) }) }

    /** True while another material layer fits ([TERRAIN_MAX_LAYERS]). */
    fun canAddLayer(layers: List<TerrainLayer>): Boolean = layers.size < TERRAIN_MAX_LAYERS

    /** Removes layer [index]; the biomes' layer rules keep pointing at the same layers. */
    fun removeLayer(layers: List<TerrainLayer>, biomes: List<Biome>, index: Int): Pair<List<TerrainLayer>, List<Biome>> {
        if (index !in layers.indices) return layers to biomes
        return remove(layers, index) to remapRules(biomes) { afterRemove(it, index) }
    }

    /** Swaps layers [a] and [b]; the biomes' layer rules follow them. */
    fun swapLayers(layers: List<TerrainLayer>, biomes: List<Biome>, a: Int, b: Int): Pair<List<TerrainLayer>, List<Biome>> {
        if (a !in layers.indices || b !in layers.indices || a == b) return layers to biomes
        return swap(layers, a, b) to remapRules(biomes) { afterSwap(it, a, b) }
    }

    /** Removes biome [index]; the climate grid keeps pointing at the same biomes. */
    fun removeBiome(biomes: List<Biome>, climate: BiomeClimate, index: Int): Pair<List<Biome>, BiomeClimate> {
        if (index !in biomes.indices) return biomes to climate
        return remove(biomes, index) to climate.copy(grid = climate.grid.map { afterRemove(it, index) })
    }

    /** Swaps biomes [a] and [b]; the climate grid follows them. */
    fun swapBiomes(biomes: List<Biome>, climate: BiomeClimate, a: Int, b: Int): Pair<List<Biome>, BiomeClimate> {
        if (a !in biomes.indices || b !in biomes.indices || a == b) return biomes to climate
        return swap(biomes, a, b) to climate.copy(grid = climate.grid.map { afterSwap(it, a, b) })
    }

    /** A new biome: one rule covering the first layer, no scatter. */
    /**
     * A scatter rule id no rule of [biomes] uses (EDT-96, REN-37). Placement seeds and remembered item state are keyed
     * by the id alone, not by the biome, so it must be unique across the terrain; it is random rather than counted, so
     * a removed rule's remembered state (taken or broken items) never passes to a new rule.
     */
    fun newScatterId(biomes: List<Biome>, random: kotlin.random.Random = kotlin.random.Random.Default): String {
        val used = scatterIds(biomes).toSet()
        while (true) {
            val id = SCATTER_ID_PREFIX + random.nextInt(0x1000000).toString(16).padStart(6, '0')
            if (id !in used) return id
        }
    }

    /** A new scatter rule for a biome of [biomes], with a unique id. */
    fun newScatterRule(biomes: List<Biome>, random: kotlin.random.Random = kotlin.random.Random.Default): ScatterRule =
        ScatterRule(id = newScatterId(biomes, random))

    /** Every scatter rule id of [biomes], in order, duplicates included. */
    fun scatterIds(biomes: List<Biome>): List<String> = biomes.flatMap { b -> b.scatter.map { it.id } }

    /** Ids used by more than one scatter rule of [biomes]: those rules share a seed and remembered state. */
    fun duplicateScatterIds(biomes: List<Biome>): Set<String> =
        scatterIds(biomes).groupingBy { it }.eachCount().filterValues { it > 1 }.keys

    const val SCATTER_ID_PREFIX = "scatter-"

    fun newBiome(count: Int): Biome = Biome(name = "Biome ${count + 1}", debugColor = listOf(1f, 0f, 1f), layerRules = listOf(LayerRule()))

    /** Cell ([row], [col]) of [climate]'s grid, 0 when the list is shorter than the grid. */
    fun gridCell(climate: BiomeClimate, row: Int, col: Int): Int = climate.grid.getOrElse(row * climate.gridSize + col) { 0 }

    /** [climate] with cell ([row], [col]) set to biome [biome]; a short grid is padded first. */
    fun setGridCell(climate: BiomeClimate, row: Int, col: Int, biome: Int): BiomeClimate {
        val n = climate.gridSize
        val grid = MutableList(n * n) { climate.grid.getOrElse(it) { 0 } }
        grid[row * n + col] = biome
        return climate.copy(grid = grid)
    }

    /** [climate] with an [size] × [size] grid; the cells both sizes share keep their biome, new ones start at 0. */
    fun resizeGrid(climate: BiomeClimate, size: Int): BiomeClimate {
        val n = size.coerceIn(TerrainRanges.GRID_SIZE.min.toInt(), TerrainRanges.GRID_SIZE.max.toInt())
        val old = climate.gridSize
        val grid = List(n * n) { i ->
            val row = i / n; val col = i % n
            if (row < old && col < old) climate.grid.getOrElse(row * old + col) { 0 } else 0
        }
        return climate.copy(gridSize = n, grid = grid)
    }

    /** Biome indices in [climate]'s grid clamped to [biomeCount] (an index past the list draws as biome 0). */
    fun clampGrid(climate: BiomeClimate, biomeCount: Int): BiomeClimate =
        climate.copy(grid = climate.grid.map { if (it in 0 until biomeCount) it else 0 })

    /** The kinds of recipe step the inspector can add, in menu order. */
    enum class StepKind { NOISE, DOMAIN_WARP, FALLOFF, TERRACE, CURVE, CLAMP }

    fun kindOf(step: TerrainStep): StepKind = when (step) {
        is TerrainStep.Noise -> StepKind.NOISE
        is TerrainStep.DomainWarp -> StepKind.DOMAIN_WARP
        is TerrainStep.Falloff -> StepKind.FALLOFF
        is TerrainStep.Terrace -> StepKind.TERRACE
        is TerrainStep.Curve -> StepKind.CURVE
        is TerrainStep.Clamp -> StepKind.CLAMP
    }

    /** A new step of [kind] with the step's own defaults. */
    fun newStep(kind: StepKind): TerrainStep = when (kind) {
        StepKind.NOISE -> TerrainStep.Noise()
        StepKind.DOMAIN_WARP -> TerrainStep.DomainWarp()
        StepKind.FALLOFF -> TerrainStep.Falloff()
        StepKind.TERRACE -> TerrainStep.Terrace()
        StepKind.CURVE -> TerrainStep.Curve()
        StepKind.CLAMP -> TerrainStep.Clamp()
    }

    /**
     * [points] with point [index] moved to ([x], [y]): x stays between its neighbours (the curve must stay sorted by x,
     * and a drag must not reorder the rows under the cursor), both within [TerrainRanges.CURVE].
     */
    fun moveCurvePoint(points: List<CurvePoint>, index: Int, x: Float, y: Float): List<CurvePoint> {
        if (index !in points.indices) return points
        val lo = points.getOrNull(index - 1)?.x ?: TerrainRanges.CURVE.min.toFloat()
        val hi = points.getOrNull(index + 1)?.x ?: TerrainRanges.CURVE.max.toFloat()
        return set(points, index, CurvePoint(x.coerceIn(lo, hi), TerrainRanges.CURVE.clamp(y)))
    }

    /** [points] with a point added halfway between the last two (or after the last one). */
    fun addCurvePoint(points: List<CurvePoint>): List<CurvePoint> {
        if (points.size < 2) return points + CurvePoint(1f, 1f)
        val a = points[points.size - 2]; val b = points.last()
        return points.toMutableList().also { it.add(points.size - 1, CurvePoint((a.x + b.x) / 2f, (a.y + b.y) / 2f)) }
    }

    /** True while a point can go: a curve keeps at least two. */
    fun canRemoveCurvePoint(points: List<CurvePoint>): Boolean = points.size > 2

    /** [debugColor] as an RGB triple (padded with 0), for the color picker. */
    fun rgb(debugColor: List<Float>): FloatArray = FloatArray(3) { debugColor.getOrElse(it) { 0f } }
}

/**
 * Bounds and drag steps of every number the terrain inspector edits (REN-51). Picked from what the generator accepts
 * and what a game needs: wide enough for a 16 km terrain, tight enough that a drag stays controllable.
 */
object TerrainRanges {
    private fun r(min: Double, max: Double, step: Double) = FieldRange(min, max, step)

    // Noise settings (NoiseSettings.problems() gives the hard limits)
    val FREQUENCY = r(0.0001, 1.0, 0.0002)
    val OCTAVES = r(1.0, NoiseSettings.MAX_OCTAVES.toDouble(), 0.05)
    val LACUNARITY = r(0.1, 8.0, 0.01)
    val GAIN = r(0.0, 2.0, 0.005)
    val WEIGHTED_STRENGTH = r(0.0, 1.0, 0.005)
    val PING_PONG_STRENGTH = r(0.0, 10.0, 0.01)
    val CELLULAR_JITTER = r(0.0, 2.0, 0.005)
    val WARP_AMPLITUDE = r(0.0, 500.0, 0.5)
    val WARP_FREQUENCY = r(0.0001, 1.0, 0.0002)
    val NOISE_AMPLITUDE = r(-10.0, 10.0, 0.01)
    val NOISE_BIAS = r(-10.0, 10.0, 0.01)

    // Recipe steps (heights in units of the height scale)
    val STEP_AMPLITUDE = r(-4.0, 4.0, 0.005)
    val STEP_OFFSET = r(-4.0, 4.0, 0.005)
    val WARP_STRENGTH = r(0.0, 1000.0, 0.5)
    val FALLOFF_EDGE = r(0.0, 2.0, 0.005)
    val FALLOFF_FLOOR = r(-2.0, 2.0, 0.005)
    val TERRACE_STEPS = r(1.0, 64.0, 0.1)
    val UNIT = r(0.0, 1.0, 0.005)
    val CLAMP = r(-4.0, 4.0, 0.005)
    val CURVE = r(-2.0, 2.0, 0.005)

    // Material layers and layer rules
    val TILING = r(0.1, 200.0, 0.05)
    val WEIGHT = r(0.0, 10.0, 0.01)
    val HEIGHT = r(-1e6, 1e6, 0.1)
    val SLOPE = r(0.0, 90.0, 0.25)
    val BLEND_HEIGHT = r(0.0, 1000.0, 0.05)
    val BLEND_SLOPE = r(0.0, 90.0, 0.1)

    // Scatter rules
    val DENSITY = r(0.0, 100.0, 0.01)
    val SPACING = r(0.1, 500.0, 0.05)
    val SCALE = r(0.01, 100.0, 0.01)
    val YAW_JITTER = r(0.0, 360.0, 1.0)
    val STREAM_RADIUS = r(1.0, 10000.0, 1.0)
    val MAX_ENTITIES = r(0.0, 10000.0, 0.5)
    val RESPAWN = r(0.0, 86400.0, 1.0)

    // Climate
    val LAPSE_RATE = r(0.0, 1.0, 0.0005)
    val GRID_SIZE = r(1.0, 6.0, 0.05)
    val BORDER_SHARPNESS = r(0.1, 32.0, 0.05)

    // Stamps
    val PRIORITY = r(-100.0, 100.0, 0.1)

    /** [range] narrowed to at least [min] (a "max" field never drops below its "min"). */
    fun atLeast(range: FieldRange, min: Float) = FieldRange(maxOf(range.min, min.toDouble()), range.max, range.step)

    /** [range] narrowed to at most [max]. */
    fun atMost(range: FieldRange, max: Float) = FieldRange(range.min, minOf(range.max, max.toDouble()), range.step)
}
