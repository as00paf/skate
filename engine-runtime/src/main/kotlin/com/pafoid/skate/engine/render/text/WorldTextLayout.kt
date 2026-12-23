package com.pafoid.skate.engine.render.text

import com.pafoid.skate.engine.render.ui.SdfFontData
import com.pafoid.skate.engine.render.ui.forEachTextLine

/**
 * Laid-out text in units of one line height: x to the right, y up, the object at the origin. The bounds enclose the
 * lines, without the distance-field padding around the glyphs.
 */
class WorldTextBlock internal constructor(
    /**
     * [FLOATS_PER_GLYPH] values per glyph: left, bottom, right and top, then the atlas u and v of the left, top, right
     * and bottom edges. The quad includes the distance-field padding.
     */
    val glyphs: FloatArray,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
) {
    val glyphCount: Int get() = glyphs.size / FLOATS_PER_GLYPH

    companion object {
        const val FLOATS_PER_GLYPH = 8
        val EMPTY = WorldTextBlock(FloatArray(0), 0f, 0f, 0f, 0f)
    }
}

/** Places the glyphs of a text on the metrics of a font atlas. */
object WorldTextLayout {
    /**
     * Each line is aligned on its own by [alignX] (0 starts at the origin, 1 ends there); [alignY] places the block (0
     * hangs below the origin, 1 stands on it). A character the font lacks shows as `?`, and spaces get no quad.
     */
    fun layout(font: SdfFontData, text: String, alignX: Float, alignY: Float): WorldTextBlock {
        if (text.isBlank()) return WorldTextBlock.EMPTY
        val lines = buildList { forEachTextLine(text) { start, end -> add(text.substring(start, end)) } }
        val scale = 1f / font.lineHeight
        val pad = font.spread * scale
        val top = lines.size * alignY
        val widest = lines.maxOf { widthOf(font, it, scale) }
        val drawn = lines.sumOf { line -> line.count { isDrawn(font, it) } }
        val glyphs = FloatArray(drawn * WorldTextBlock.FLOATS_PER_GLYPH)
        var at = 0
        lines.forEachIndexed { row, line ->
            var pen = -widthOf(font, line, scale) * alignX
            val y = top - row + pad
            for (c in line) {
                val glyph = font.glyphOf(c) ?: continue
                if (!c.isWhitespace()) {
                    glyphs[at] = pen - pad
                    glyphs[at + 1] = y - glyph.h * scale
                    glyphs[at + 2] = pen - pad + glyph.w * scale
                    glyphs[at + 3] = y
                    glyphs[at + 4] = glyph.x / font.width.toFloat()
                    glyphs[at + 5] = glyph.y / font.height.toFloat()
                    glyphs[at + 6] = (glyph.x + glyph.w) / font.width.toFloat()
                    glyphs[at + 7] = (glyph.y + glyph.h) / font.height.toFloat()
                    at += WorldTextBlock.FLOATS_PER_GLYPH
                }
                pen += glyph.advance * scale
            }
        }
        return WorldTextBlock(glyphs, -widest * alignX, top - lines.size, widest * (1f - alignX), top)
    }

    private fun isDrawn(font: SdfFontData, c: Char): Boolean = !c.isWhitespace() && font.glyphOf(c) != null

    private fun widthOf(font: SdfFontData, line: String, scale: Float): Float {
        var width = 0f
        for (c in line) font.glyphOf(c)?.let { width += it.advance * scale }
        return width
    }
}
