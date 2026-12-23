package com.pafoid.skate.engine.render.ui

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

private const val HALF_COVERED = 127.5f
private const val OUTLINE = 128f

/**
 * Distances from texel centres to a glyph's outline: the line where the interpolated coverage is one half, traced as
 * one or two segments through each square of four neighbouring texels.
 */
internal class SdfOutlineField(
    private val coverage: ByteArray,
    private val w: Int,
    private val h: Int,
    private val spread: Int,
) {
    private val nearestSq = FloatArray(w * h) { (spread * spread).toFloat() }
    private val crossings = FloatArray(MAX_CROSSINGS * 2)
    private var crossingCount = 0

    fun build(): ByteArray {
        for (y in 0 until h - 1) for (x in 0 until w - 1) trace(x, y)
        return ByteArray(w * h) { i ->
            val distance = sqrt(nearestSq[i])
            val signed = if (value(i) > HALF_COVERED) distance else -distance
            (OUTLINE + signed / spread * OUTLINE).toInt().coerceIn(0, 255).toByte()
        }
    }

    private fun value(index: Int): Float = (coverage[index].toInt() and 0xFF).toFloat()

    private fun trace(x: Int, y: Int) {
        val topLeft = value(y * w + x)
        val topRight = value(y * w + x + 1)
        val bottomLeft = value((y + 1) * w + x)
        val bottomRight = value((y + 1) * w + x + 1)
        crossingCount = 0
        cross(topLeft, topRight) { t -> add(x + t, y.toFloat()) }
        cross(topRight, bottomRight) { t -> add(x + 1f, y + t) }
        cross(bottomLeft, bottomRight) { t -> add(x + t, y + 1f) }
        cross(topLeft, bottomLeft) { t -> add(x.toFloat(), y + t) }
        for (i in 0 until crossingCount - 1 step 2) spreadFrom(i * 2)
    }

    private inline fun cross(from: Float, to: Float, found: (Float) -> Unit) {
        if (from > HALF_COVERED != to > HALF_COVERED) found((HALF_COVERED - from) / (to - from))
    }

    private fun add(x: Float, y: Float) {
        crossings[crossingCount * 2] = x
        crossings[crossingCount * 2 + 1] = y
        crossingCount++
    }

    private fun spreadFrom(at: Int) {
        val ax = crossings[at]
        val ay = crossings[at + 1]
        val dx = crossings[at + 2] - ax
        val dy = crossings[at + 3] - ay
        val lengthSq = dx * dx + dy * dy
        for (y in first(min(ay, ay + dy))..last(max(ay, ay + dy), h)) {
            for (x in first(min(ax, ax + dx))..last(max(ax, ax + dx), w)) {
                val along = if (lengthSq > 0f) (((x - ax) * dx + (y - ay) * dy) / lengthSq).coerceIn(0f, 1f) else 0f
                val offX = ax + along * dx - x
                val offY = ay + along * dy - y
                val index = y * w + x
                nearestSq[index] = min(nearestSq[index], offX * offX + offY * offY)
            }
        }
    }

    private fun first(low: Float): Int = max(0, floor(low).toInt() - spread)

    private fun last(high: Float, size: Int): Int = min(size - 1, ceil(high).toInt() + spread)

    private companion object {
        const val MAX_CROSSINGS = 4
    }
}
