package com.pafoid.skate.templates

import com.pafoid.skate.engine.terrain.ScatterInstance
import com.pafoid.skate.engine.terrain.TerrainChunkBuilder
import com.pafoid.skate.engine.terrain.TerrainGenerator
import com.pafoid.skate.engine.terrain.TerrainLayout
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.hypot

class BigIslandTestListTest {

    private fun generator(seed: Long): TerrainGenerator {
        val t = BigIslandTemplate.terrain()
        val biomes = t.biomes.mapIndexed { i, biome ->
            biome.copy(scatter = biome.scatter + BigIslandTemplate.crateRule(i))
        }
        return TerrainGenerator(
            recipe = t.recipe,
            stamps = t.stamps,
            layout = TerrainLayout(t.effectiveSize(), t.effectiveSpacing(), t.chunkQuads),
            heightScale = t.heightScaleMetres,
            projectSeed = seed,
            seedName = t.seedName,
            biomes = biomes,
            climate = t.climate,
        )
    }

    private fun scatterFromParkToMountains(g: TerrainGenerator): List<ScatterInstance> {
        val layout = g.layout
        val columns = layout.chunkX(-HALF_WIDTH)..layout.chunkX(HALF_WIDTH)
        val rows = layout.chunkZ(MOUNTAINS_Z)..layout.chunkZ(BigIslandTemplate.PLATEAU_Z + HALF_WIDTH)
        return rows.flatMap { cz -> columns.flatMap { cx -> TerrainChunkBuilder.build(g, cx, cz).scatter } }
            .filter { abs(it.x) <= HALF_WIDTH && it.z >= MOUNTAINS_Z }
    }

    private fun goal(fr: Boolean): String =
        BigIslandTemplate.instructions.strings(fr).single { it.startsWith("${Instructions.GOAL_KEY}=") }

    @Test
    fun Goal_NamesStreamingScatterAndOcean_InEnglishAndFrench() {
        val english = listOf("large world", "terrain streaming", "scatter", "ocean")
        val french = listOf("grand monde", "terrain chargé par blocs", "dispersion", "océan")
        english.forEach { assertTrue(it in goal(fr = false), it) }
        french.forEach { assertTrue(it in goal(fr = true), it) }
    }

    @Test
    fun Scatter_PutsCratesOnThePlateau_AndRocksOnTheWayToTheMountains_OverSeveralSeeds() {
        for (seed in listOf(1L, 7L, 42L, 1234L, 20_251_205L, 987_654_321L, -5L, 31_337L)) {
            val g = generator(seed)
            val (crates, rocks) = scatterFromParkToMountains(g)
                .partition { g.scatterEntries[it.rule].rule.prefab == BigIslandTemplate.CRATE_PREFAB }
            val nearest = rocks.minOfOrNull {
                hypot(it.x - BigIslandTemplate.PLATEAU_X, it.z - BigIslandTemplate.PLATEAU_Z)
            }
            assertTrue(crates.size >= MIN_CRATES, "seed $seed: only ${crates.size} crates")
            assertTrue(rocks.size >= MIN_ROCKS, "seed $seed: only ${rocks.size} rocks before the mountains")
            assertTrue(nearest != null && nearest >= ROCK_FREE_RADIUS, "seed $seed: a rock $nearest m from the park")
        }
    }
}

private const val HALF_WIDTH = 100f
private const val MOUNTAINS_Z = 0f
private const val ROCK_FREE_RADIUS = 599f
private const val MIN_CRATES = 3
private const val MIN_ROCKS = 10
