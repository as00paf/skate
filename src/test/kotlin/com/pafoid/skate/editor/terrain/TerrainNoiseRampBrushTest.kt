package com.pafoid.skate.editor.terrain

import com.pafoid.skate.editor.commands.terrain.TerrainStrokeCommand
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.TerrainRuntime
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/** EDT-97: the Noise and Ramp sculpt brushes, their seams and their undo. */
class TerrainNoiseRampBrushTest {

    /** 32 m terrain, 1 m spacing, 8-quad chunks: samples -16..16 on each axis. */
    private fun built(preset: TerrainPreset = TerrainPreset.FLAT): TerrainComponent =
        TerrainComponent(sizeMetres = 32f, sampleSpacing = 1f, chunkQuads = 8, heightScaleMetres = 10f, recipe = preset.recipe(),
            streaming = TerrainStreaming.OFF, seedName = "terrain/noise-ramp-test").also {
            assertTrue(it.runtime.ensureBuilt(it.key(1L), parallel = false))
        }

    private fun h(t: TerrainComponent, x: Float, z: Float) = t.runtime.heightField!!.heightAt(x, z)

    private fun assertSeamsClosed(runtime: TerrainRuntime) {
        val layout = runtime.layout!!
        val n = layout.chunksPerSide * layout.chunkQuads
        for (gz in 0..n) for (gx in 0..n) {
            val owner = TerrainBrush.heightAt(runtime, gx, gz)!!
            TerrainBrush.forEachCopy(runtime, gx, gz, ownOnly = false) { chunk, i, j ->
                assertEquals(owner, chunk.height(i, j), 0f, "sample ($gx, $gz) in chunk (${chunk.cx}, ${chunk.cz})")
            }
        }
    }

    private fun heights(t: TerrainComponent) = t.runtime.chunks.associate { (it.cx to it.cz) to it.heights.copyOf() }

    @Test
    fun Noise_IsDeterministic_Bounded_AndVaries() {
        val values = (0 until 400).map { i -> TerrainBrush.noise(i * 0.37f - 70f, i * 0.91f - 40f, 4f) }
        assertTrue(values.all { it in -1f..1f }, "within [-1, 1]")
        assertTrue(values.any { it > 0.1f } && values.any { it < -0.1f }, "both signs: $values")
        assertEquals(TerrainBrush.noise(3.3f, -7.1f, 4f), TerrainBrush.noise(3.3f, -7.1f, 4f), "a pure function of the position")
        // Continuous: a small step moves the value a little
        assertTrue(abs(TerrainBrush.noise(5f, 5f, 8f) - TerrainBrush.noise(5.01f, 5f, 8f)) < 0.02f)
        // A bigger scale gives smoother ground: neighbouring metres differ less on average
        fun roughness(scale: Float) = (0 until 200).sumOf { i -> abs(TerrainBrush.noise(i.toFloat(), 0.5f, scale) - TerrainBrush.noise(i + 1f, 0.5f, scale)).toDouble() }
        assertTrue(roughness(40f) < roughness(2f))
    }

    @Test
    fun NoiseBrush_RaisesAndLowers_WithinStrength_InsideTheRadiusOnly_SeamsClosed() {
        val t = built()
        val r = TerrainEditRecorder()
        // (0, 0) is a corner shared by four chunks
        val changed = TerrainBrush.sculpt(t.runtime, TerrainTool.NOISE, 0f, 0f, 6f, 2f, 0.5f, 0f, r, noiseScale = 2f)
        assertTrue(changed > 0)
        val inside = (-5..5).flatMap { x -> (-5..5).map { z -> h(t, x.toFloat(), z.toFloat()) } }
        assertTrue(inside.any { it > 0f } && inside.any { it < 0f }, "bumps up and down: $inside")
        assertTrue(inside.all { abs(it) <= 1f + 1e-5f }, "at most strength × dt = 1 m")
        assertEquals(0f, h(t, 7f, 0f), 0f, "nothing outside the radius")
        assertSeamsClosed(t.runtime)
        assertTrue(r.before.isNotEmpty())
    }

    @Test
    fun RampBrush_BuildsAStraightSlope_FromTheStrokeStartToTheBrush() {
        val t = built()
        val r = TerrainEditRecorder()
        // From (-8, 0) at 0 m to (8, 0) at 4 m, applied until it settles
        repeat(20) {
            TerrainBrush.sculpt(t.runtime, TerrainTool.RAMP, 8f, 0f, 4f, 50f, 1f, 0f, r, rampFrom = Vector3f(-8f, 0f, 0f), rampTo = 4f)
        }
        for (x in -8..8) {
            val expected = (x + 8) / 16f * 4f
            assertEquals(expected, h(t, x.toFloat(), 0f), 1e-3f, "on the line at x = $x")
            assertEquals(expected, h(t, x.toFloat(), 1.5f), 1e-3f, "level across the flat core at x = $x")
        }
        // Past the ends the height stays at the end heights; far to the side the ground is untouched
        assertEquals(0f, h(t, -9f, 0f), 1e-3f)
        assertEquals(4f, h(t, 9f, 0f), 1e-3f)
        assertEquals(0f, h(t, 0f, 5f), 0f)
        assertSeamsClosed(t.runtime)
    }

    @Test
    fun RampBrush_BlendsAtTheStrengthRate_AndWithoutAStartActsLikeFlatten() {
        val t = built()
        val r = TerrainEditRecorder()
        // strength × dt = 0.5: half way to the target in the core
        TerrainBrush.sculpt(t.runtime, TerrainTool.RAMP, 8f, 0f, 4f, 1f, 0.5f, 0f, r, rampFrom = Vector3f(-8f, 0f, 0f), rampTo = 4f)
        assertEquals(1f, h(t, 0f, 0f), 1e-4f, "half of 2 m at the middle")

        val flat = built()
        TerrainBrush.sculpt(flat.runtime, TerrainTool.RAISE, 0f, 0f, 4f, 2f, 1f, 0f, TerrainEditRecorder())
        // No start given: the slope collapses to the point, so the ground goes to the flatten height
        repeat(20) { TerrainBrush.sculpt(flat.runtime, TerrainTool.RAMP, 0f, 0f, 4f, 50f, 1f, 0.5f, TerrainEditRecorder()) }
        assertEquals(0.5f, h(flat, 0f, 0f), 1e-3f)
        assertEquals(0.5f, h(flat, 1f, 1f), 1e-3f)
    }

    @Test
    fun SegmentSamples_HaveAFlatCore_FallOffToTheRadius_AndPositionAlongTheSegment() {
        val layout = built().runtime.layout!!
        val samples = TerrainBrush.segmentSamples(layout, -8f, 0f, 8f, 0f, 4f)
        fun at(x: Int, z: Int) = samples.single { it.gx == x + 16 && it.gz == z + 16 }
        assertEquals(1f, at(0, 0).weight); assertEquals(1f, at(0, 2).weight)
        assertTrue(at(0, 3).weight in 0.01f..0.99f)
        assertTrue(samples.none { it.gx == 16 && it.gz == 20 }, "4 m to the side is outside")
        assertEquals(0f, at(-8, 0).t); assertEquals(0.5f, at(0, 0).t); assertEquals(1f, at(8, 0).t)
        assertEquals(1f, at(10, 0).t, "clamped past the end")
    }

    @Test
    fun NoiseAndRampStrokes_UndoAndRedo_BitExactly() {
        for (tool in listOf(TerrainTool.NOISE, TerrainTool.RAMP)) {
            val t = built(TerrainPreset.ROLLING_HILLS)
            val original = heights(t)
            val r = TerrainEditRecorder()
            repeat(5) { TerrainBrush.sculpt(t.runtime, tool, 4f, 3f, 5f, 3f, 0.1f, 1f, r, rampFrom = Vector3f(-6f, 2f, -4f), rampTo = 1f) }
            val edited = heights(t)
            assertTrue(edited.any { (k, v) -> !v.contentEquals(original.getValue(k)) }, "$tool changed the ground")
            val command = TerrainStrokeCommand(t, r.before, r.after(t.runtime), painted = false) {}

            command.undo()
            heights(t).forEach { (k, v) -> assertArrayEquals(original.getValue(k), v, "$tool undo") }
            command.execute()
            heights(t).forEach { (k, v) -> assertArrayEquals(edited.getValue(k), v, "$tool redo") }
        }
    }

    @Test
    fun ToolState_ClampsTheNoiseSize_AndBothToolsSculpt() {
        val s = TerrainToolState()
        s.noiseScale = 0f; assertEquals(TerrainToolState.MIN_NOISE_SCALE, s.noiseScale)
        s.noiseScale = 1e6f; assertEquals(TerrainToolState.MAX_NOISE_SCALE, s.noiseScale)
        assertTrue(TerrainTool.NOISE.sculpt && TerrainTool.RAMP.sculpt)
    }
}
