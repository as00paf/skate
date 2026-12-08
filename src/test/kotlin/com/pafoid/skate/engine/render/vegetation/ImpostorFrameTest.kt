package com.pafoid.skate.engine.render.vegetation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.math.cos
import kotlin.math.sin

/** REN-38 slice 38d (REN-29 §4.3): impostor framing, view selection (mirrors the shader) and edge dilation. */
class ImpostorFrameTest {
    @Test
    fun frame_FitsTheModelWithAMargin_CentredOnItsAxis() {
        // 2 m wide (radius 1 on XZ), 4 m tall from y = 0: the tile is the height plus the margin, centred on y = 2
        val frame = ImpostorFrame.of(listOf(floatArrayOf(-1f, 0f, 0f, 1f, 4f, 0f, 0f, 2f, 1f)))
        assertEquals(4f * (1f + 2f * ImpostorFrame.MARGIN), frame.side, 1e-5f)
        assertEquals(2f - frame.side / 2f, frame.bottom, 1e-5f)
        // Wider than tall: the width rules
        assertEquals(6f * (1f + 2f * ImpostorFrame.MARGIN), ImpostorFrame.of(listOf(floatArrayOf(3f, 0f, 0f, 0f, 1f, 0f))).side, 1e-5f)
    }

    @Test
    fun views_TheBakedDirectionPicksItsView_InBetweenBlendsTheNearestTwo() {
        for (i in 0 until ImpostorFrame.VIEWS) {
            val (x, z) = ImpostorFrame.viewDirection(i)
            val v = ImpostorFrame.views(x, z)
            assertEquals(i, if (v.blend > 0.999f) v.second else v.first, "view $i")
            assertEquals(0f, minOf(v.blend, 1f - v.blend), 1e-4f)
        }
        // Halfway between views 7 and 0 (wraps around)
        val a = 2.0 * Math.PI * 7.5 / ImpostorFrame.VIEWS
        val v = ImpostorFrame.views(sin(a).toFloat(), cos(a).toFloat())
        assertEquals(7, v.first); assertEquals(0, v.second); assertEquals(0.5f, v.blend, 1e-4f)
    }

    @Test
    fun dilate_SpreadsColourIntoTransparentNeighbours_KeepingAlpha() {
        val argb = IntArray(5) // one row: covered red texel in the middle
        argb[2] = 0xFFFF0000.toInt()
        ImpostorFrame.dilate(argb, 5, 1, iterations = 1)
        assertEquals(0x00FF0000, argb[1]); assertEquals(0x00FF0000, argb[3])
        assertEquals(0, argb[0], "one iteration reaches one texel")
        assertEquals(0xFFFF0000.toInt(), argb[2])
    }
}
