package com.pafoid.skate.engine.procedural.noise

import com.pafoid.skate.engine.procedural.noise.FastNoiseLite.CellularDistanceFunction
import com.pafoid.skate.engine.procedural.noise.FastNoiseLite.CellularReturnType
import com.pafoid.skate.engine.procedural.noise.FastNoiseLite.DomainWarpType
import com.pafoid.skate.engine.procedural.noise.FastNoiseLite.FractalType
import com.pafoid.skate.engine.procedural.noise.FastNoiseLite.NoiseType
import com.pafoid.skate.engine.procedural.noise.FastNoiseLite.RotationType3D
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.random.Random

class FastNoiseLiteTest {

    private val points: List<FloatArray> = Random(20261205).let { r ->
        List(256) { i ->
            when (i % 4) {
                0 -> FloatArray(3) { r.nextFloat() * 400f - 200f }
                1 -> FloatArray(3) { r.nextFloat() * 20000f - 10000f }
                2 -> FloatArray(3) { r.nextInt(-50, 50) + (r.nextFloat() - 0.5f) * 1e-3f }
                else -> FloatArray(3) { r.nextFloat() * 2f - 1f }
            }
        }
    }

    private fun noise(seed: Int) = FastNoiseLite(seed).apply {
        frequency = 0.037f
        octaves = 4
        lacunarity = 1.9f
        gain = 0.55f
        weightedStrength = 0.3f
        pingPongStrength = 1.7f
        cellularJitter = 0.8f
        domainWarpAmp = 23f
    }

    private fun MutableMap<String, Long>.fold(key: String, value: Float) {
        this[key] = (this[key] ?: 17L) * 31 + value.toRawBits()
    }

    private fun sampleNoise(sums: MutableMap<String, Long>, n: FastNoiseLite) {
        for (p in points) {
            sums.fold("noise-${n.noiseType}-2d", n.getNoise(p[0], p[1]))
            sums.fold("noise-${n.noiseType}-3d", n.getNoise(p[0], p[1], p[2]))
        }
    }

    /**
     * Checksums of 171,520 samples over every noise type, fractal, 3D rotation, cellular mode and warp, recorded from
     * the upstream Java FastNoiseLite 1.1.1 when this port replaced it (the port matched it on every sample).
     */
    @Test
    fun everyMode_MatchesUpstreamJavaOutput() {
        val sums = sortedMapOf<String, Long>()
        for (seed in intArrayOf(1337, -98765)) {
            for (type in NoiseType.entries) for (fractal in listOf(FractalType.NONE, FractalType.FBM, FractalType.RIDGED, FractalType.PING_PONG)) {
                for (rotation in RotationType3D.entries) {
                    sampleNoise(sums, noise(seed).apply { noiseType = type; fractalType = fractal; rotationType3D = rotation })
                }
            }
            for (distance in CellularDistanceFunction.entries) for (ret in CellularReturnType.entries) {
                sampleNoise(sums, noise(seed).apply { noiseType = NoiseType.CELLULAR; cellularDistanceFunction = distance; cellularReturnType = ret })
            }
        }
        for (seed in intArrayOf(1337, -98765)) for (warp in DomainWarpType.entries) {
            for (fractal in listOf(FractalType.NONE, FractalType.DOMAIN_WARP_PROGRESSIVE, FractalType.DOMAIN_WARP_INDEPENDENT)) {
                for (rotation in RotationType3D.entries) {
                    val n = noise(seed).apply { domainWarpType = warp; fractalType = fractal; rotationType3D = rotation }
                    for (p in points) {
                        val v2 = Vector2f(p[0], p[1]).also { n.domainWarp(it) }
                        sums.fold("warp-$warp-2d", v2.x); sums.fold("warp-$warp-2d", v2.y)
                        val v3 = Vector3f(p[0], p[1], p[2]).also { n.domainWarp(it) }
                        sums.fold("warp-$warp-3d", v3.x); sums.fold("warp-$warp-3d", v3.y); sums.fold("warp-$warp-3d", v3.z)
                    }
                }
            }
        }
        assertEquals(UPSTREAM, sums)
    }

    @Test
    fun defaultInstance_MatchesUpstreamDefaults() {
        val n = FastNoiseLite()
        assertEquals(0f, n.getNoise(0f, 0f))
        assertEquals(n.getNoise(12.5f, -7.25f), FastNoiseLite(1337).getNoise(12.5f, -7.25f))
    }
}

private val UPSTREAM = sortedMapOf(
    "noise-CELLULAR-2d" to -4652076256112704772L,
    "noise-CELLULAR-3d" to -7480910762185364275L,
    "noise-OPEN_SIMPLEX2-2d" to 8435486302030728180L,
    "noise-OPEN_SIMPLEX2-3d" to 5931575996831218525L,
    "noise-OPEN_SIMPLEX2S-2d" to 5181166820471987164L,
    "noise-OPEN_SIMPLEX2S-3d" to 2399766328746831580L,
    "noise-PERLIN-2d" to -3965728344981444248L,
    "noise-PERLIN-3d" to 2113901071189366393L,
    "noise-VALUE-2d" to 4490413701060619833L,
    "noise-VALUE-3d" to -1828634799604412985L,
    "noise-VALUE_CUBIC-2d" to -4724645975159485622L,
    "noise-VALUE_CUBIC-3d" to -7463558950659379585L,
    "warp-BASIC_GRID-2d" to -4255198349423484453L,
    "warp-BASIC_GRID-3d" to 5311762350021799224L,
    "warp-OPEN_SIMPLEX2-2d" to -5317931081327343385L,
    "warp-OPEN_SIMPLEX2-3d" to 4329541802255863958L,
    "warp-OPEN_SIMPLEX2_REDUCED-2d" to -6407399306533244569L,
    "warp-OPEN_SIMPLEX2_REDUCED-3d" to -127607992964610488L,
)
