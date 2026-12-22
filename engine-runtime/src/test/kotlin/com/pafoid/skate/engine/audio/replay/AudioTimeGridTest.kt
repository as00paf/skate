package com.pafoid.skate.engine.audio.replay

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class AudioTimeGridTest {

    @Test
    fun evenRates_GiveEveryFrameTheSameSamples() {
        val grid = AudioTimeGrid(fps = 30, sampleRate = 48_000)
        (0L until 100L).forEach { assertEquals(1600, grid.samplesFor(it)) }
        assertEquals(1600, grid.maxSamplesPerFrame)
    }

    @Test
    fun aRemainder_IsCarriedFromFrameToFrame() {
        val grid = AudioTimeGrid(fps = 24, sampleRate = 44_100)
        assertEquals(setOf(1837, 1838), (0L until 48L).map { grid.samplesFor(it) }.toSet())
        assertEquals(44_100L * 2, (0L until 48L).sumOf { grid.samplesFor(it).toLong() })
        assertEquals(1838, grid.maxSamplesPerFrame)
    }

    @Test
    fun tenMinutes_AudioDoesNotDriftFromVideo() {
        for (fps in listOf(24, 30, 60)) for (rate in listOf(44_100, 48_000)) {
            val grid = AudioTimeGrid(fps, rate)
            val frames = 10L * 60 * fps
            val summed = (0L until frames).sumOf { grid.samplesFor(it).toLong() }
            assertEquals(grid.sampleStart(frames), summed)
            val drift = abs(summed.toDouble() / rate - frames.toDouble() / fps)
            assertTrue(drift < 1.0 / rate, "fps $fps rate $rate drifts $drift s")
        }
    }

    @Test
    fun anyFrameCount_AudioLengthIsWithinOneFrameOfTheVideo() {
        val grid = AudioTimeGrid(fps = 30, sampleRate = 44_100)
        for (frames in 1L..200L) {
            val audio = grid.sampleStart(frames).toDouble() / 44_100
            assertTrue(abs(audio - frames / 30.0) < 1.0 / 30, "$frames frames")
        }
    }

    @Test
    fun frameTimes_AreOnTheExportGrid() {
        val grid = AudioTimeGrid(fps = 30, sampleRate = 48_000)
        assertEquals(2.0, grid.timeOf(0, inTime = 2.0), 1e-12)
        assertEquals(2.0 + 45.0 / 30, grid.timeOf(45, inTime = 2.0), 1e-12)
    }

    @Test
    fun frameCount_FloorsTheRangeAndAbsorbsRounding() {
        assertEquals(300, AudioTimeGrid.frameCount(0.0, 10.0, 30))
        assertEquals(30, AudioTimeGrid.frameCount(0.1, 0.1 + 1.0, 30))
        assertEquals(15, AudioTimeGrid.frameCount(0.0, 0.52, 30))
        assertEquals(0, AudioTimeGrid.frameCount(5.0, 4.0, 30))
    }
}
