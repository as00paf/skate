package com.pafoid.skate.engine.assets.decode

import com.pafoid.skate.engine.assets.decode.desktop.AwtFontSource
import com.pafoid.skate.engine.assets.decode.desktop.DesktopAudioDecoder
import com.pafoid.skate.engine.assets.decode.desktop.StbImageDecoder
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.render.ui.SdfGenerator
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.ceil

class DesktopDecodersTest {
    private val png = File("src/main/resources/textures/lightbulb.png")
    private val webp = File(javaClass.getResource("/webp/sample_lossless.webp").orFail().toURI())

    private fun tone(name: String) = File(javaClass.getResource("/audio/$name").orFail().toURI()).path

    private fun direct(bytes: ByteArray) = ByteBuffer.allocateDirect(bytes.size).put(bytes).flip()

    @Test
    fun Stb_DecodesFilesAndMemory_FallsBackToWebP_AndLeavesTheInputAlone() {
        val stb = StbImageDecoder()
        val file = stb.decodeFile(png.path).orFail()
        val encoded = direct(png.readBytes())
        val memory = stb.decode(encoded).orFail()
        assertEquals(0, encoded.position())
        assertEquals(file.width * file.height * 4, memory.pixels.remaining())
        assertEquals(4, memory.channels)
        assertEquals(file.pixels, memory.pixels)
        val own = stb.decodeFile(png.path, channels = 0).orFail()
        assertTrue(own.channels in 1..4)
        listOf(file, memory, own).forEach { stb.free(it.pixels) }

        val w = stb.decodeFile(webp.path).orFail()
        assertEquals(4, w.channels)
        stb.free(w.pixels)
        assertNull(stb.decodeFile(webp.path, channels = 3), "WebP decodes to RGBA only")
        assertNull(stb.decode(direct(byteArrayOf(1, 2, 3))))
        assertNotNull(stb.failureReason())
    }

    @Test
    fun Audio_DecodesTheBundledWav_AndStreamsMp3AndTheBundledSong() {
        val audio = DesktopAudioDecoder()
        val stroke = audio.decode("assets/Sounds/Water/stroke_01.wav")
        assertEquals(1, stroke.channels)
        assertTrue(stroke.bitsPerSample in setOf(8, 16))
        assertTrue(stroke.durationInSeconds in 0.05f..3f, "${stroke.durationInSeconds}")

        val song = AssetPaths().localPath(EngineDefaults.Sounds.MUSIC)
        for (path in listOf(tone("tone-stereo-44k.mp3"), song)) {
            audio.openStream(path, mono = true).use { stream ->
                assertEquals(1, stream.channels, path)
                assertTrue(stream.read(ShortArray(4096)) > 0, path)
            }
        }
        val mpeg2 = runCatching { audio.decode(tone("tone-mono-22k-mpeg2.mp3")) }
        assertTrue(mpeg2.isFailure, "MPEG-2 is refused, as JavaMP3 always did")
    }

    /** SdfGenerator.generate's Java2D half, rebuilt on FontFace: what the font seam must reproduce exactly. */
    @Test
    fun Java2DFace_RasterizesTheSameAtlasAsSdfGenerator() {
        val chars = (32..126).toList().toIntArray()
        val px = 32; val spread = 4; val atlasWidth = 512
        val face = AwtFontSource().open(null, px)
        val expected = SdfGenerator.generate(face, chars, spread, atlasWidth)

        val lineHeight = face.ascent + face.descent
        val cellH = lineHeight + 2 * spread
        val cells = LinkedHashMap<Int, IntArray>()
        var penX = 0; var penY = 0
        for (code in chars.distinct().filter(face::canDisplay)) {
            val cellW = ceil(face.advance(code)).toInt() + 2 * spread
            if (penX + cellW > atlasWidth) { penX = 0; penY += cellH }
            cells[code] = intArrayOf(penX, penY, cellW)
            penX += cellW
        }
        val height = penY + cellH
        val coverage = face.rasterize(atlasWidth, height, cells.map { (code, c) ->
            PlacedGlyph(code, (c[0] + spread).toFloat(), (c[1] + spread + face.ascent).toFloat())
        })
        val distances = ByteArray(atlasWidth * height)
        for ((_, c) in cells) {
            val cell = ByteArray(c[2] * cellH)
            for (y in 0 until cellH) System.arraycopy(coverage, (c[1] + y) * atlasWidth + c[0], cell, y * c[2], c[2])
            val field = SdfGenerator.distanceField(cell, c[2], cellH, spread)
            for (y in 0 until cellH) System.arraycopy(field, y * c[2], distances, (c[1] + y) * atlasWidth + c[0], c[2])
        }
        assertEquals(expected.height, height)
        assertEquals(expected.lineHeight, lineHeight.toFloat())
        assertEquals(expected.glyphs.keys, cells.keys)
        assertArrayEquals(expected.distances, distances)
    }
}
