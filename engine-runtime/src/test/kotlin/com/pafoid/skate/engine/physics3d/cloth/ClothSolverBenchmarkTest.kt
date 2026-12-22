package com.pafoid.skate.engine.physics3d.cloth

import com.pafoid.skate.engine.environment.WindField
import org.joml.Vector3f
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import kotlin.math.cos
import kotlin.math.sin

/** Manual, not in CI: set `SKATE_BENCHMARK=1`. One jacket (3 × 8 cylinder, 8 body capsules, breeze) per 60 Hz frame. */
class ClothSolverBenchmarkTest {
    private val rows = 3
    private val columns = 8
    private val batch = 5000

    private fun jacket(lowQuality: Boolean): ClothSolver {
        val rest = FloatArray(rows * columns * 3)
        for (r in 0 until rows) for (c in 0 until columns) {
            val angle = c * 2.0 * Math.PI / columns
            val o = (r * columns + c) * 3
            rest[o] = 0.2f * cos(angle).toFloat()
            rest[o + 1] = 1f - r * 0.12f
            rest[o + 2] = 0.15f * sin(angle).toFloat()
        }
        val profile = ClothProfile()
        val s = ClothSolver(clothGrid(rows, columns, rest, profile), profile)
        s.lowQuality = lowQuality
        s.wind = WindField(speed = WindField.BREEZE)
        s.capsules.resize(8)
        val a = Vector3f()
        val b = Vector3f()
        for (c in 0 until 8) {
            val side = 0.05f * (c - 4)
            s.capsules.set(c, a.set(side, 1.1f - 0.1f * c, 0f), b.set(side, 0.6f - 0.1f * c, 0f), 0.1f)
        }
        return s
    }

    private fun measure(s: ClothSolver): List<Double> {
        var t = 0f
        fun frame() {
            t += 1f / 60f
            val rest = s.topology.rest
            for (i in 0 until s.particleCount) s.setTarget(i, rest[i * 3] + 3f * t, rest[i * 3 + 1], rest[i * 3 + 2])
            s.advance(1f / 60f)
        }
        repeat(20_000) { frame() }
        return List(10) {
            val start = System.nanoTime()
            repeat(batch) { frame() }
            (System.nanoTime() - start) / 1000.0 / batch
        }
    }

    @Test
    fun benchmark_jacketPerFrame() {
        assumeTrue(System.getenv("SKATE_BENCHMARK") == "1", "manual benchmark: set SKATE_BENCHMARK=1")
        for (low in listOf(false, true)) {
            val runs = measure(jacket(low))
            val sorted = runs.sorted()
            val batches = runs.joinToString { "%.2f".format(it) }
            val median = "%.2f".format(sorted[sorted.size / 2])
            println("cloth bench lowQuality=$low µs/frame per batch: $batches; median $median")
        }
    }
}
