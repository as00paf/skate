package com.pafoid.skate.engine.render.text

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class WorldTextLayoutTest {
    private val font = testFont()

    private fun bounds(b: WorldTextBlock) = floatArrayOf(b.minX, b.minY, b.maxX, b.maxY)
    private fun left(b: WorldTextBlock, glyph: Int) = b.glyphs[glyph * WorldTextBlock.FLOATS_PER_GLYPH]

    @Test
    fun WorldTextLayout_PlacesPaddedQuadsInLineHeightsWithAtlasCoordinates() {
        val block = WorldTextLayout.layout(font, "ab", 0f, 0f)

        assertEquals(2, block.glyphCount)
        val a = floatArrayOf(-0.1f, -1.1f, 0.6f, 0.1f, 0f, 0f, 0.14f, 0.48f)
        val b = floatArrayOf(0.4f, -1.1f, 1.6f, 0.1f, 0.2f, 0f, 0.44f, 0.48f)
        assertArrayEquals(a + b, block.glyphs, EPS)
    }

    @Test
    fun WorldTextLayout_AlignmentMovesTheBlockAroundTheOrigin() {
        fun aligned(at: Float) = bounds(WorldTextLayout.layout(font, "ab", at, at))
        assertArrayEquals(floatArrayOf(0f, -1f, 1.5f, 0f), aligned(0f), EPS)
        assertArrayEquals(floatArrayOf(-0.75f, -0.5f, 0.75f, 0.5f), aligned(0.5f), EPS)
        assertArrayEquals(floatArrayOf(-1.5f, 0f, 0f, 1f), aligned(1f), EPS)
    }

    @Test
    fun WorldTextLayout_LinesStackDownwardAndAlignOnTheirOwn() {
        val block = WorldTextLayout.layout(font, "bb\r\na", 1f, 0f)

        assertArrayEquals(floatArrayOf(-2f, -2f, 0f, 0f), bounds(block), EPS)
        assertEquals(3, block.glyphCount)
        assertEquals(-0.5f - 0.1f, left(block, 2), EPS)
        assertEquals(-1f + 0.1f, block.glyphs[2 * WorldTextBlock.FLOATS_PER_GLYPH + 3], EPS)
    }

    @Test
    fun WorldTextLayout_SpacesAdvanceWithoutAQuad() {
        val block = WorldTextLayout.layout(font, "a a", 0f, 0f)

        assertEquals(2, block.glyphCount)
        assertEquals(0.75f - 0.1f, left(block, 1), EPS)
    }

    @Test
    fun WorldTextLayout_UnknownCharacterShowsAsQuestionMark_OrIsSkippedWithoutOne() {
        assertArrayEquals(
            WorldTextLayout.layout(font, "a?", 0f, 0f).glyphs,
            WorldTextLayout.layout(font, "a\u4e00", 0f, 0f).glyphs,
            EPS,
        )
        val skipped = WorldTextLayout.layout(testFont(withFallback = false), "\u4e00a", 0f, 0f)
        assertEquals(1, skipped.glyphCount)
        assertEquals(0.5f, skipped.maxX, EPS)
    }

    @Test
    fun WorldTextLayout_BlankTextIsEmpty() {
        assertSame(WorldTextBlock.EMPTY, WorldTextLayout.layout(font, "", 0f, 0f))
        assertSame(WorldTextBlock.EMPTY, WorldTextLayout.layout(font, " \n ", 0f, 0f))
    }

    private companion object {
        const val EPS = 1e-5f
    }
}
