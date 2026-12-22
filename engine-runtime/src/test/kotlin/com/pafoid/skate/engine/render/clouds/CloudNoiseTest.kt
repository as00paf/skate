package com.pafoid.skate.engine.render.clouds

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class CloudNoiseTest {
    private val samples = (0..20).map { it / 20f }

    @Test
    fun Perlin2_RepeatsAtTheBorders() {
        for (t in samples) {
            assertEquals(TilingNoise.perlin2(0f, t, 4, 7), TilingNoise.perlin2(1f, t, 4, 7), 1e-5f, "x border at $t")
            assertEquals(TilingNoise.perlin2(t, 0f, 4, 7), TilingNoise.perlin2(t, 1f, 4, 7), 1e-5f, "y border at $t")
        }
    }

    @Test
    fun Worley2_RepeatsAtTheBorders() {
        for (t in samples) {
            assertEquals(TilingNoise.worley2(0f, t, 5, 3), TilingNoise.worley2(1f, t, 5, 3), 1e-5f, "x border at $t")
            assertEquals(TilingNoise.worley2(t, 0f, 5, 3), TilingNoise.worley2(t, 1f, 5, 3), 1e-5f, "y border at $t")
        }
    }

    @Test
    fun Noise3_RepeatsOnEveryFace() {
        for (a in samples) for (b in samples.take(5)) {
            assertEquals(TilingNoise.perlin3(0f, a, b, 4, 1), TilingNoise.perlin3(1f, a, b, 4, 1), 1e-5f)
            assertEquals(TilingNoise.perlin3(a, b, 0f, 4, 1), TilingNoise.perlin3(a, b, 1f, 4, 1), 1e-5f)
            assertEquals(TilingNoise.worley3(a, 0f, b, 4, 1), TilingNoise.worley3(a, 1f, b, 4, 1), 1e-5f)
            assertEquals(TilingNoise.worley3(a, b, 0f, 4, 1), TilingNoise.worley3(a, b, 1f, 4, 1), 1e-5f)
        }
    }

    @Test
    fun Noise_StaysInRange_AndVaries() {
        val perlin = ArrayList<Float>()
        val worley = ArrayList<Float>()
        for (y in 0 until 64) for (x in 0 until 64) {
            perlin += TilingNoise.perlin2(x / 64f, y / 64f, 8, 5)
            worley += TilingNoise.worley2(x / 64f, y / 64f, 8, 5)
        }
        assertTrue(perlin.all { it in -1.5f..1.5f }, "perlin ${perlin.min()}..${perlin.max()}")
        assertTrue(perlin.max() - perlin.min() > 0.8f, "perlin barely varies")
        assertTrue(worley.all { it in 0f..1f })
        assertTrue(worley.max() > 0.9f && worley.min() < 0.4f, "worley ${worley.min()}..${worley.max()}")
    }

    @Test
    fun WeatherMap_SameSeedSameBytes_OtherSeedDiffers() {
        val a = CloudNoise.weatherMap(42, 32)
        assertArrayEquals(a, CloudNoise.weatherMap(42, 32))
        assertFalse(a.contentEquals(CloudNoise.weatherMap(43, 32)))
        assertEquals(32 * 32 * 4, a.size)
    }

    @Test
    fun WeatherMap_CoversSomeOfTheSky_AndIsOpaque() {
        val map = CloudNoise.weatherMap(42, 64)
        val coverage = (0 until 64 * 64).map { map[it * 4].toInt() and 0xFF }
        assertTrue(coverage.max() > 150 && coverage.min() < 100, "coverage ${coverage.min()}..${coverage.max()}")
        assertTrue((0 until 64 * 64).all { map[it * 4 + 3] == (-1).toByte() })
    }

    @Test
    fun FlatDetail_WrapsWithoutASeam() {
        val size = 64
        val map = CloudNoise.flatDetail(9, size)
        fun r(x: Int, y: Int) = map[(y * size + x) * 4].toInt() and 0xFF
        var seam = 0.0
        var inside = 0.0
        for (y in 0 until size) {
            seam += abs(r(size - 1, y) - r(0, y))
            inside += abs(r(size / 2, y) - r(size / 2 + 1, y))
        }
        assertTrue(seam <= inside * 2 + size, "seam $seam against neighbours $inside")
    }

    @Test
    fun Volumes_AreDeterministic_AndSized() {
        val shape = CloudNoise.shape(5, 8)
        assertEquals(8 * 8 * 8 * 4, shape.size)
        assertArrayEquals(shape, CloudNoise.shape(5, 8))
        val detail = CloudNoise.detail(5, 8)
        assertEquals(8 * 8 * 8 * 4, detail.size)
        assertArrayEquals(detail, CloudNoise.detail(5, 8))
        assertFalse(shape.contentEquals(CloudNoise.shape(6, 8)))
    }
}
