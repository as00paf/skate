package com.pafoid.skate.engine.render.capture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class LuminanceStatsTest {

    private fun grey(width: Int, height: Int, level: (Int, Int) -> Int): CapturedFrame {
        val rgba = ByteArray(width * height * 4)
        for (y in 0 until height) for (x in 0 until width) {
            val i = (y * width + x) * 4
            val v = level(x, y).toByte()
            rgba[i] = v; rgba[i + 1] = v; rgba[i + 2] = v; rgba[i + 3] = -1
        }
        return CapturedFrame(width, height, rgba)
    }

    @Test
    fun Luma_UsesRec709Weights() {
        assertEquals(0, LuminanceStats.luma(0x000000FF))
        assertEquals(255, LuminanceStats.luma(0xFFFFFFFF.toInt()))
        assertEquals(54, LuminanceStats.luma(0xFF0000FF.toInt()))
        assertEquals(182, LuminanceStats.luma(0x00FF00FF))
        assertEquals(18, LuminanceStats.luma(0x0000FFFF))
    }

    @Test
    fun Of_ARamp_GivesItsPercentiles() {
        // 100 columns of levels 100..199
        val stats = LuminanceStats.of(grey(100, 2) { x, _ -> 100 + x })
        assertEquals(LuminanceStats(low = 101, median = 149, high = 197), stats)
        assertEquals(96, stats.spread)
    }

    @Test
    fun Of_ARegion_IgnoresPixelsOutsideIt() {
        val frame = grey(10, 10) { x, _ -> if (x < 5) 20 else 230 }
        assertEquals(LuminanceStats(230, 230, 230), LuminanceStats.of(frame, x0 = 5))
        assertEquals(LuminanceStats(20, 20, 20), LuminanceStats.of(frame, x1 = 5))
    }

    @Test
    fun Of_ARegionOutsideTheFrame_Throws() {
        assertThrows<IllegalArgumentException> { LuminanceStats.of(grey(4, 4) { _, _ -> 0 }, x1 = 5) }
        assertThrows<IllegalArgumentException> { LuminanceStats.of(grey(4, 4) { _, _ -> 0 }, y0 = 2, y1 = 2) }
    }

    @Test
    fun Matches_ComparesEveryPercentileWithinTheTolerance() {
        val a = LuminanceStats(80, 120, 145)
        assertTrue(a.matches(LuminanceStats(82, 119, 147), tolerance = 2))
        assertFalse(a.matches(LuminanceStats(80, 120, 160), tolerance = 2))
        // A washed-out copy: dark end lifted, same median
        assertFalse(a.matches(LuminanceStats(100, 120, 145), tolerance = 2))
    }
}
