package com.pafoid.skate.engine.assets.cooked

import com.pafoid.skate.engine.render.ui.SdfFont
import com.pafoid.skate.engine.render.ui.SdfFontData
import com.pafoid.skate.engine.ui.FontCharset
import com.pafoid.skate.engine.ui.FontImportSettings
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

class CookedFontFormatTest {
    @TempDir
    lateinit var dir: File

    private val settings = FontImportSettings(basePx = 24, spread = 4, atlasWidth = 256, charset = FontCharset.ASCII)

    private fun assertSame(e: SdfFontData, a: SdfFontData) {
        assertEquals(e.width to e.height, a.width to a.height)
        assertEquals(e.lineHeight, a.lineHeight)
        assertEquals(e.ascent, a.ascent)
        assertEquals(e.spread, a.spread)
        assertArrayEquals(e.distances, a.distances)
        assertEquals(e.glyphs.keys.toList(), a.glyphs.keys.toList())
        e.glyphs.forEach { (code, g) ->
            val b = a.glyphs.getValue(code)
            assertEquals(listOf(g.x, g.y, g.w, g.h), listOf(b.x, b.y, b.w, b.h))
            assertEquals(g.advance, b.advance)
        }
    }

    @Test
    fun RoundTrip_IsTheGeneratedAtlas() {
        val ttf = File("assets/Fonts/VictorMono-Regular.ttf")
        val data = SdfFont.generate(ttf, settings)
        assertSame(data, CookedFontFormat.decode(CookedFontFormat.encode(data)))
    }

    @Test
    fun Decode_RefusesForeignNewerAndShortFiles() {
        val bytes = CookedFontFormat.encode(SdfFont.generate(null, settings))
        assertThrows<IOException> { CookedFontFormat.decode("OTTO....".toByteArray()) }
        assertThrows<IOException> { CookedFontFormat.decode(bytes.copyOf(bytes.size / 2)) }
        val newer = bytes.copyOf().also { ByteBuffer.wrap(it).putInt(4, CookedFontFormat.VERSION + 1) }
        assertThrows<IOException> { CookedFontFormat.decode(newer) }
    }

    @Test
    fun ReadFile_FindsTheBakedAtlas_ButNotAStaleOne() {
        val font = File(dir, "a.ttf").apply { writeText("font") }
        val baked = File(dir, "a.ttf.sdffont").apply { writeBytes(CookedFontFormat.encode(SdfFont.generate(null, settings))) }
        font.setLastModified(baked.lastModified() - 2000)
        assertEquals(256, CookedFonts.readFile(font.path).orFail().width)
        font.setLastModified(baked.lastModified() + 2000)
        assertNull(CookedFonts.readFile(font.path))
    }
}
