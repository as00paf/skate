package com.pafoid.skate.engine.assets.decode.desktop

import com.pafoid.skate.engine.assets.decode.FontFace
import com.pafoid.skate.engine.assets.decode.FontSource
import com.pafoid.skate.engine.assets.decode.PlacedGlyph
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File

/** Desktop [FontSource]: Java2D, headless, anti-aliased with fractional metrics. */
class AwtFontSource : FontSource {
    override fun open(file: File?, px: Int): FontFace {
        System.setProperty("java.awt.headless", "true")
        // From a stream: Java2D keeps a font created from a File open, and Windows then refuses to delete or rename it.
        val font = if (file != null) file.inputStream().use { Font.createFont(Font.TRUETYPE_FONT, it) } else Font(Font.SANS_SERIF, Font.BOLD, 1)
        return AwtFontFace(font.deriveFont(px.toFloat()))
    }

    private class AwtFontFace(private val font: Font) : FontFace {
        private val probe = BufferedImage(1, 1, BufferedImage.TYPE_BYTE_GRAY).createGraphics().also { it.font = font }
        private val frc = probe.fontRenderContext
        override val ascent: Int = probe.fontMetrics.ascent
        override val descent: Int = probe.fontMetrics.descent

        init {
            probe.dispose()
        }

        override fun canDisplay(codePoint: Int): Boolean = font.canDisplay(codePoint)

        override fun advance(codePoint: Int): Float = font.getStringBounds(String(Character.toChars(codePoint)), frc).width.toFloat()

        override fun rasterize(width: Int, height: Int, glyphs: List<PlacedGlyph>): ByteArray {
            val image = BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY)
            val g = image.createGraphics()
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
            g.font = font
            g.color = Color.WHITE
            for (glyph in glyphs) g.drawString(String(Character.toChars(glyph.codePoint)), glyph.x, glyph.y)
            g.dispose()
            return ByteArray(width * height).also { image.raster.getDataElements(0, 0, width, height, it) }
        }
    }
}
