package com.pafoid.skate.engine.render.text

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.core.StringSource
import com.pafoid.skate.engine.render.ui.SdfFontData
import com.pafoid.skate.engine.render.ui.SdfGlyph

/** Line height 20, spread 2: `a` is half a line wide, `b` a whole line, a space a quarter; `?` is a whole line. */
internal fun testFont(withFallback: Boolean = true) = SdfFontData(
    width = 100, height = 50, distances = ByteArray(5000),
    glyphs = buildMap {
        put('a'.code, SdfGlyph(0, 0, 14, 24, 10f))
        put('b'.code, SdfGlyph(20, 0, 24, 24, 20f))
        put(' '.code, SdfGlyph(50, 0, 9, 24, 5f))
        if (withFallback) put('?'.code, SdfGlyph(60, 0, 24, 24, 20f))
    },
    lineHeight = 20f, ascent = 16f, spread = 2,
)

private fun quietLogger() = LoggerService().apply { consoleSink = { _, _ -> } }

internal fun testStrings() = StringManager(quietLogger(), logSource = "game").apply {
    addStrings(StringSource.memory("t", mapOf(
        "t.properties" to "sign=ab\nsign.args=a %s\nitem=b".toByteArray(),
        "t_fr.properties" to "sign=bbb\nitem=aa".toByteArray(),
    )))
}
