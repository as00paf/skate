package com.pafoid.skate.engine.render.capture

import kotlin.math.abs

/**
 * Contrast of a frame region as percentiles of its Rec.709 luma (0..255, from the stored sRGB bytes): [low] the 2nd,
 * [median] the 50th, [high] the 98th. A washed-out frame has a narrow [spread]; two hosts that show the same frame
 * (editor Play, the exported game) have the same three values.
 */
data class LuminanceStats(val low: Int, val median: Int, val high: Int) {
    val spread: Int get() = high - low

    /** Every percentile within [tolerance] levels of [other]'s. */
    fun matches(other: LuminanceStats, tolerance: Int): Boolean =
        abs(low - other.low) <= tolerance && abs(median - other.median) <= tolerance &&
            abs(high - other.high) <= tolerance

    companion object {
        /** Of the pixels in columns [x0] until [x1], rows [y0] until [y1] (top-left origin) of [frame]. */
        fun of(frame: CapturedFrame, x0: Int = 0, y0: Int = 0, x1: Int = frame.width,
            y1: Int = frame.height): LuminanceStats {
            require(x0 in 0 until x1 && x1 <= frame.width && y0 in 0 until y1 && y1 <= frame.height) {
                "region [$x0, $x1) x [$y0, $y1) outside the ${frame.width} x ${frame.height} frame"
            }
            val histogram = IntArray(LEVELS)
            for (y in y0 until y1) for (x in x0 until x1) histogram[luma(frame.pixel(x, y))]++
            val count = (x1 - x0) * (y1 - y0)
            return LuminanceStats(percentile(histogram, count, 0.02), percentile(histogram, count, 0.5),
                percentile(histogram, count, 0.98))
        }

        /** Rec.709 luma of a packed 0xRRGGBBAA pixel, rounded, 0..255. */
        fun luma(rgba: Int): Int {
            val r = rgba ushr 24 and 0xFF
            val g = rgba ushr 16 and 0xFF
            val b = rgba ushr 8 and 0xFF
            return ((2126 * r + 7152 * g + 722 * b + 5000) / 10000).coerceIn(0, LEVELS - 1)
        }

        /** The lowest level with at least [fraction] of [count] pixels at or below it. */
        private fun percentile(histogram: IntArray, count: Int, fraction: Double): Int {
            val rank = maxOf(1L, Math.ceil(fraction * count).toLong())
            var seen = 0L
            for (level in histogram.indices) {
                seen += histogram[level]
                if (seen >= rank) return level
            }
            return LEVELS - 1
        }

        private const val LEVELS = 256
    }
}
