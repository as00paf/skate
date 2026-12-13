package com.pafoid.skate.templates

import com.pafoid.skate.engine.terrain.BiomePresets
import com.pafoid.skate.engine.terrain.TerrainGenerator
import com.pafoid.skate.engine.terrain.TerrainLayout
import com.pafoid.skate.engine.terrain.TerrainWeights
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.stb.STBImageWrite.stbi_write_png
import org.lwjgl.system.MemoryUtil
import java.io.File
import kotlin.math.atan
import kotlin.math.hypot

/**
 * The Big Island's shape over several project seeds: one island with a closed coastline, mountains in the middle, the
 * plateau on dry lowland away from the peaks, and mostly grass. Writes a shaded map per seed to `build/bigisland-shape`.
 */
class BigIslandTerrainShapeTest {
    private val step = 32f
    private val n = (BigIslandTemplate.TERRAIN_SIZE / step).toInt()
    private val half = BigIslandTemplate.TERRAIN_SIZE / 2f
    private val out = File("build/bigisland-shape").apply { mkdirs() }

    private class Map(val heights: FloatArray, val layer: IntArray)

    private fun generator(seed: Long): TerrainGenerator {
        val t = BigIslandTemplate.terrain()
        return TerrainGenerator(t.recipe, t.stamps, TerrainLayout(t.effectiveSize(), t.effectiveSpacing(), 64), t.heightScaleMetres,
            seed, t.seedName, 0, t.biomes, t.climate)
    }

    private fun pos(i: Int) = -half + (i + 0.5f) * step

    private fun map(g: TerrainGenerator): Map {
        val heights = FloatArray(n * n)
        val layer = IntArray(n * n) { -1 }
        val biomes = FloatArray(g.biomes.size)
        val layers = FloatArray(TerrainWeights.LAYERS)
        for (j in 0 until n) for (i in 0 until n) {
            val x = pos(i); val z = pos(j)
            val h = g.heightAt(x, z)
            heights[j * n + i] = h
            if (h <= BigIslandTemplate.SEA_LEVEL) continue
            val slope = Math.toDegrees(atan(hypot(g.heightAt(x + 2f, z) - g.heightAt(x - 2f, z), g.heightAt(x, z + 2f) - g.heightAt(x, z - 2f)) / 4.0)).toFloat()
            g.biomeMap!!.weightsAt(x, z, h, biomes)
            TerrainWeights.layerWeights(g.biomes, biomes, h, slope, layers)
            layer[j * n + i] = layers.indices.maxBy { layers[it] }
        }
        return Map(heights, layer)
    }

    /** Land cells connected to the one under the plateau (4-neighbour flood fill). */
    private fun island(m: Map): BooleanArray {
        val seen = BooleanArray(n * n)
        val start = ((BigIslandTemplate.PLATEAU_Z + half) / step).toInt() * n + ((BigIslandTemplate.PLATEAU_X + half) / step).toInt()
        val stack = ArrayDeque(listOf(start))
        while (stack.isNotEmpty()) {
            val c = stack.removeLast()
            if (seen[c] || m.heights[c] <= BigIslandTemplate.SEA_LEVEL) continue
            seen[c] = true
            val i = c % n; val j = c / n
            if (i > 0) stack.add(c - 1); if (i < n - 1) stack.add(c + 1)
            if (j > 0) stack.add(c - n); if (j < n - 1) stack.add(c + n)
        }
        return seen
    }

    private fun png(file: File, m: Map) {
        val buf = MemoryUtil.memAlloc(n * n * 3)
        try {
            for (c in 0 until n * n) {
                val h = m.heights[c]
                val shade = (0.55f + 0.45f * (h / BigIslandTemplate.HEIGHT_SCALE)).coerceIn(0f, 1f)
                val rgb = when (m.layer[c]) {
                    -1 -> floatArrayOf(0.1f, 0.25f, 0.6f)
                    BiomePresets.SAND -> floatArrayOf(0.95f, 0.85f, 0.5f)
                    BiomePresets.GRASS -> floatArrayOf(0.3f, 0.7f, 0.25f)
                    BiomePresets.ROCK -> floatArrayOf(0.5f, 0.5f, 0.52f)
                    else -> floatArrayOf(1f, 1f, 1f)
                }
                for (k in 0..2) buf.put((rgb[k] * shade * 255f).toInt().coerceIn(0, 255).toByte())
            }
            buf.flip()
            stbi_write_png(file.absolutePath, n, n, 3, buf, n * 3)
        } finally {
            MemoryUtil.memFree(buf)
        }
    }

    @Test
    fun BigIsland_OverSeveralSeeds_IsOneMountainousIsland_WithThePlateauOnGreenLowland() {
        val report = StringBuilder()
        val failures = ArrayList<String>()
        fun check(ok: Boolean, what: String) { if (!ok) failures += what }
        for (seed in SEEDS) {
            val m = map(generator(seed))
            png(File(out, "seed-$seed.png"), m)
            val land = m.heights.indices.filter { m.heights[it] > BigIslandTemplate.SEA_LEVEL }
            val island = island(m)
            val mainShare = land.count { island[it] } / land.size.toFloat()
            val rim = m.heights.indices.filter { val i = it % n; val j = it / n; i == 0 || j == 0 || i == n - 1 || j == n - 1 }
            val peak = land.maxBy { m.heights[it] }
            val peakDist = hypot(pos(peak % n) - BigIslandTemplate.PLATEAU_X, pos(peak / n) - BigIslandTemplate.PLATEAU_Z)
            val nearPlateau = land.filter {
                val d = hypot(pos(it % n) - BigIslandTemplate.PLATEAU_X, pos(it / n) - BigIslandTemplate.PLATEAU_Z)
                d < 350f
            }
            val nearMax = nearPlateau.maxOf { m.heights[it] }
            val share = { layer: Int -> land.count { m.layer[it] == layer } / land.size.toFloat() }
            val coast = land.maxOf { hypot(pos(it % n), pos(it / n)) }
            val line = "seed %d: land %.0f%%, main island %.0f%%, peak %.0f m %.0f m from the plateau, near plateau max %.0f m, farthest land %.0f m, sand %.0f%% grass %.0f%% rock %.0f%% snow %.0f%%, min %.0f m"
                .format(seed, 100f * land.size / m.heights.size, 100f * mainShare, m.heights[peak], peakDist, nearMax, coast,
                    100f * share(0), 100f * share(1), 100f * share(2), 100f * share(3), m.heights.min())
            report.appendLine(line)
            println(line)

            check(rim.all { m.heights[it] < BigIslandTemplate.SEA_LEVEL }, "coastline not closed: $line")
            check(mainShare > 0.95f, "the land is not one island: $line")
            check(land.size.toFloat() / m.heights.size in 0.15f..0.6f, "land share: $line")
            check(m.heights.min() >= -0.3f * BigIslandTemplate.HEIGHT_SCALE - 0.01f && m.heights[peak] <= BigIslandTemplate.HEIGHT_SCALE + 0.01f, "heights out of range: $line")
            check(m.heights[peak] > 100f, "no mountains: $line")
            check(peakDist > 500f, "the highest peak is next to the plateau: $line")
            check(nearMax < 70f, "the plateau sits among high ground: $line")
            check(share(BiomePresets.GRASS) > 0.5f && share(BiomePresets.ROCK) < 0.3f, "biomes: $line")
            check(share(BiomePresets.SAND) > 0.01f, "no beaches: $line")
        }
        File(out, "report.txt").writeText(report.toString())
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }
}

private val SEEDS = listOf(1L, 7L, 42L, 1234L, 20_251_205L, 987_654_321L, -5L, 31_337L)
