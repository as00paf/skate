package com.pafoid.skate.engine.render.ui

import com.pafoid.skate.engine.assets.decode.FontFace
import com.pafoid.skate.engine.assets.decode.FontSource
import com.pafoid.skate.engine.assets.decode.PlacedGlyph
import com.pafoid.skate.engine.assets.decode.PlatformDecoders
import com.pafoid.skate.engine.ui.FontCharset
import com.pafoid.skate.engine.ui.FontImportSettings
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File

/** GUI-30: SDF atlases are built through `PlatformDecoders.fonts`, byte for byte as the Java2D generator built them. */
class SdfFontPlatformTest {

    @AfterEach
    fun reset() = PlatformDecoders.reset()

    @Test
    fun theDefaultFont_IsByteIdenticalToTheJava2DGenerator() {
        assertSameAtlas(Font(Font.SANS_SERIF, Font.BOLD, 1), null, FontImportSettings())
    }

    @Test
    fun aTrueTypeFile_IsByteIdenticalToTheJava2DGenerator() {
        val ttf = File("assets/Fonts/VictorMono-Regular.ttf")
        val settings = FontImportSettings(basePx = 32, spread = 6, atlasWidth = 512)
        assertSameAtlas(Font.createFont(Font.TRUETYPE_FONT, ttf), ttf, settings)
    }

    @Test
    fun estimate_MatchesTheJava2DLayout() {
        val s = FontImportSettings().sanitized()
        val legacy = Legacy.layout(Font(Font.SANS_SERIF, Font.BOLD, 1), s.charset.chars, s.basePx, s.spread, s.atlasWidth)
        val layout = SdfFont.estimate(null, s)
        assertEquals(legacy.atlasHeight, layout.atlasHeight)
        assertEquals(legacy.lineHeight, layout.lineHeight)
        assertEquals(legacy.ascent, layout.ascent)
        assertEquals(legacy.glyphs.keys.toList(), layout.glyphs.keys.toList())
    }

    @Test
    fun theFontComesFromThePlatformFontSource() {
        val opened = mutableListOf<Pair<File?, Int>>()
        PlatformDecoders.fonts = object : FontSource {
            override fun open(file: File?, px: Int): FontFace {
                opened += file to px
                return BlockFace(px)
            }
        }
        val data = SdfFont.generate(null, FontImportSettings(basePx = 20, spread = 2, atlasWidth = 128, charset = FontCharset.ASCII))
        assertEquals(listOf<Pair<File?, Int>>(null to 20), opened)
        assertEquals(20f, data.lineHeight)
        assertEquals(16f, data.ascent)
        val a = data.glyphs.getValue('A'.code)
        assertEquals(10f, a.advance)
        assertEquals(10 + 2 * 2, a.w)
        assertTrue(' '.code !in data.glyphs, "a character the face cannot draw is left out")
        val centre = data.distances[(a.y + a.h / 2) * data.width + a.x + a.w / 2].toInt() and 0xFF
        assertTrue(centre > 128, "inside the rasterized block")
    }

    @Test
    fun noRuntimeUiFile_ImportsJavaAwt() {
        val root = File("src/main/kotlin/com/pafoid/skate/engine")
        val files = listOf("ui", "render/ui").flatMap { dir -> root.resolve(dir).walk().filter { it.extension == "kt" }.toList() }
        assertTrue(files.size > 10, "the runtime UI sources are found")
        val offenders = files.filter { f -> f.readLines().any { it.trimStart().startsWith("import java.awt") } }.map { it.name }
        assertEquals(emptyList<String>(), offenders, "fonts come from PlatformDecoders.fonts, not Java2D")
    }

    private fun assertSameAtlas(awt: Font, file: File?, settings: FontImportSettings) {
        val s = settings.sanitized()
        val expected = Legacy.generate(awt, s.charset.chars, s.basePx, s.spread, s.atlasWidth)
        val actual = SdfFont.generate(file, settings)
        assertEquals(expected.width, actual.width)
        assertEquals(expected.height, actual.height)
        assertEquals(expected.lineHeight, actual.lineHeight)
        assertEquals(expected.ascent, actual.ascent)
        assertEquals(expected.spread, actual.spread)
        assertEquals(expected.glyphs.keys.toList(), actual.glyphs.keys.toList())
        for ((code, g) in expected.glyphs) {
            val o = actual.glyphs.getValue(code)
            assertEquals(listOf(g.x, g.y, g.w, g.h), listOf(o.x, o.y, o.w, o.h), "cell of $code")
            assertEquals(g.advance, o.advance, "advance of $code")
        }
        assertArrayEquals(expected.distances, actual.distances)
    }

    /** 10 px wide, 16 px ascent, 4 px descent; draws a full block for letters, nothing else. */
    private class BlockFace(px: Int) : FontFace {
        override val ascent = px * 4 / 5
        override val descent = px - ascent
        override fun canDisplay(codePoint: Int) = Character.isLetter(codePoint)
        override fun advance(codePoint: Int) = 10f
        override fun rasterize(width: Int, height: Int, glyphs: List<PlacedGlyph>): ByteArray {
            val out = ByteArray(width * height)
            for (g in glyphs) for (y in (g.y - ascent).toInt() until g.y.toInt()) for (x in g.x.toInt() until g.x.toInt() + 10) {
                out[y * width + x] = -1
            }
            return out
        }
    }

    /** The Java2D generator as it was before GUI-30, kept verbatim as the reference. */
    private object Legacy {
        fun layout(font: Font, chars: IntArray, basePx: Int, spread: Int, atlasWidth: Int): SdfGenerator.Layout {
            System.setProperty("java.awt.headless", "true")
            val scaled = font.deriveFont(basePx.toFloat())
            val probe = BufferedImage(1, 1, BufferedImage.TYPE_BYTE_GRAY).createGraphics()
            probe.font = scaled
            val metrics = probe.fontMetrics
            val ascent = metrics.ascent
            val lineHeight = ascent + metrics.descent
            val frc = probe.fontRenderContext
            probe.dispose()

            val cellH = lineHeight + 2 * spread
            val glyphs = LinkedHashMap<Int, SdfGlyph>()
            var penX = 0
            var penY = 0
            for (code in chars.distinct().filter { scaled.canDisplay(it) }) {
                val adv = scaled.getStringBounds(String(Character.toChars(code)), frc).width.toFloat()
                val cellW = kotlin.math.ceil(adv).toInt() + 2 * spread
                if (penX + cellW > atlasWidth) { penX = 0; penY += cellH }
                glyphs[code] = SdfGlyph(penX, penY, cellW, cellH, adv)
                penX += cellW
            }
            return SdfGenerator.Layout(glyphs, atlasWidth, penY + cellH, lineHeight, ascent)
        }

        fun generate(font: Font, chars: IntArray, basePx: Int, spread: Int, atlasWidth: Int): SdfFontData {
            val layout = layout(font, chars, basePx, spread, atlasWidth)
            val scaled = font.deriveFont(basePx.toFloat())
            val glyphs = layout.glyphs
            val atlasHeight = layout.atlasHeight

            val image = BufferedImage(atlasWidth, atlasHeight, BufferedImage.TYPE_BYTE_GRAY)
            val g = image.createGraphics()
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
            g.font = scaled
            g.color = Color.WHITE
            for ((code, glyph) in glyphs) {
                g.drawString(String(Character.toChars(code)), (glyph.x + spread).toFloat(), (glyph.y + spread + layout.ascent).toFloat())
            }
            g.dispose()
            val coverage = ByteArray(atlasWidth * atlasHeight)
            image.raster.getDataElements(0, 0, atlasWidth, atlasHeight, coverage)

            val distances = ByteArray(atlasWidth * atlasHeight)
            for (glyph in glyphs.values) {
                val cell = ByteArray(glyph.w * glyph.h)
                for (yy in 0 until glyph.h) System.arraycopy(coverage, (glyph.y + yy) * atlasWidth + glyph.x, cell, yy * glyph.w, glyph.w)
                val field = SdfGenerator.distanceField(cell, glyph.w, glyph.h, spread)
                for (yy in 0 until glyph.h) System.arraycopy(field, yy * glyph.w, distances, (glyph.y + yy) * atlasWidth + glyph.x, glyph.w)
            }
            return SdfFontData(atlasWidth, atlasHeight, distances, glyphs, layout.lineHeight.toFloat(), layout.ascent.toFloat(), spread)
        }
    }
}
