package com.pafoid.skate.engine.render.ui

import com.pafoid.skate.engine.assets.data.Texture
import kotlin.math.max

/** Fixed cells, row-major, starting at [firstChar]. */
class GridFont(
    val texture: Texture,
    val columns: Int,
    val rows: Int,
    val firstChar: Int = 32,
    /** Width divided by height. */
    val cellAspect: Float = 0.5f,
) : UiFont {
    override fun measure(text: String, size: Float): Float {
        var longest = 0
        forEachTextLine(text) { start, end -> longest = max(longest, end - start) }
        return longest * size * cellAspect
    }

    override fun draw(list: UiDrawList, text: String, x: Float, y: Float, size: Float, r: Float, g: Float, b: Float, a: Float): Float =
        list.drawText(this, text, x, y, size * cellAspect, size, r, g, b, a)

    /** Null when the font does not contain it. */
    fun uv(c: Char): FloatArray? {
        val i = c.code - firstChar
        if (i !in 0 until columns * rows) return null
        val col = i % columns
        val row = i / columns
        return floatArrayOf(col / columns.toFloat(), row / rows.toFloat(), (col + 1) / columns.toFloat(), (row + 1) / rows.toFloat())
    }
}

/** Returns the width of the widest line. Unknown characters still advance; a line break starts a line [cellH] below. */
fun UiDrawList.drawText(
    font: GridFont, text: String, x: Float, y: Float, cellW: Float, cellH: Float,
    r: Float = 1f, g: Float = 1f, b: Float = 1f, a: Float = 1f,
): Float {
    var top = y
    var longest = 0
    forEachTextLine(text) { start, end ->
        for (i in start until end) {
            val left = x + (i - start) * cellW
            font.uv(text[i])?.let {
                drawGlyph(font.texture, left, top, cellW, cellH, it[0], it[1], it[2], it[3], r, g, b, a)
            }
        }
        longest = max(longest, end - start)
        top += cellH
    }
    return longest * cellW
}
