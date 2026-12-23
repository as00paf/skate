package com.pafoid.skate.engine.render.ui

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.decode.desktop.AwtFontSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.sqrt

class SdfFontTest {

    @Test
    fun SdfGenerator_DistanceIsHalfOnEdgeAndMonotonicAcrossIt() {
        val w = 20
        val cov = ByteArray(w * 5) { i -> if (i % w >= 10) -1 else 0 }
        val f = SdfGenerator.distanceField(cov, w, 5, 6)
        fun at(x: Int) = f[2 * w + x].toInt() and 0xFF
        assertTrue(at(9) < 128 && at(10) >= 128)
        assertEquals(0, at(0))
        assertEquals(255, at(19))
        for (x in 1 until w) assertTrue(at(x) >= at(x - 1))
    }

    @Test
    fun SdfGenerator_PlacesASlantedEdgeBetweenTexels_FromItsAntialiasedCoverage() {
        val size = 32
        val spread = 6
        val slope = 0.3f
        val length = sqrt(1f + slope * slope)
        fun toEdge(x: Float, y: Float) = (y - 10.2f - slope * x) / length
        val steps = 16
        val coverage = ByteArray(size * size) { i ->
            val inside = (0 until steps * steps).count { s ->
                val x = i % size + (s % steps + 0.5f) / steps - 0.5f
                val y = i / size + (s / steps + 0.5f) / steps - 0.5f
                toEdge(x, y) > 0f
            }
            (inside * 255 / (steps * steps)).toByte()
        }

        val field = SdfGenerator.distanceField(coverage, size, size, spread)

        for (y in 0 until size) for (x in spread until size - spread) {
            val expected = toEdge(x.toFloat(), y.toFloat())
            if (abs(expected) > spread - 1) continue
            val actual = ((field[y * size + x].toInt() and 0xFF) - 128) * spread / 128f
            assertEquals(expected, actual, 0.12f, "distance at $x, $y")
        }
    }

    @Test
    fun SdfGenerator_GeneratesGlyphsWithMetricsAndInsideOutsideDistances() {
        val data = SdfGenerator.generate(AwtFontSource().open(null, 32), intArrayOf('I'.code, ' '.code, 'é'.code), spread = 4, atlasWidth = 256)
        val i = data.glyphs.getValue('I'.code)
        assertTrue(i.advance > 0f)
        val values = (0 until i.h).flatMap { y -> (0 until i.w).map { x -> data.distances[(i.y + y) * data.width + i.x + x].toInt() and 0xFF } }
        assertTrue(values.any { it > 200 }, "glyph interior")
        assertTrue(values.any { it < 60 }, "outside")
        assertEquals(i.h, data.glyphs.getValue(' '.code).h)
    }

    @Test
    fun SdfFont_MeasureScalesLinearlyWithSizeAndDrawEmitsSdfQuads() {
        val data = SdfFontData(
            64, 32, ByteArray(64 * 32),
            mapOf('a'.code to SdfGlyph(0, 0, 20, 30, 10f), '?'.code to SdfGlyph(20, 0, 20, 30, 12f)),
            lineHeight = 22f, ascent = 18f, spread = 4,
        )
        val font = SdfFont(Texture(64, 32, 1, 4), data)
        assertEquals(20f, font.measure("aa", 22f), 0.001f)
        assertEquals(80f, font.measure("aa", 88f), 0.001f)
        assertEquals(font.measure("a?", 22f), font.measure("az", 22f), 0.001f, "unknown chars use '?'")
        val list = UiDrawList()
        font.draw(list, "aa", 0f, 0f, 44f)
        assertEquals(2, list.quadCount)
        val stride = com.pafoid.skate.engine.utils.RenderConsts2D.VERTEX_SIZE
        assertEquals(UiDrawList.SDF_MODE, list.vertexData[9])
        assertEquals(-8f, list.vertexData[0], 0.001f) // pen minus scaled spread
        assertEquals(20f - 8f, list.vertexData[4 * stride], 0.001f)
    }

    @Test
    fun SdfShader_SdfMarkerNeverCollidesWithEncodedEntityIds() {
        assertTrue(UiDrawList.SDF_MODE < -0.5f)
        assertTrue(com.pafoid.skate.engine.utils.EntityIdEncoder.encode(0) >= 1f)
    }
}
