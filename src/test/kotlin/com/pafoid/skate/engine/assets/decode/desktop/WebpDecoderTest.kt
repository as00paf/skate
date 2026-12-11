package com.pafoid.skate.engine.assets.decode.desktop

import com.pafoid.skate.engine.assets.loaders.TextureLoader
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.stb.STBImage.stbi_image_free
import java.io.File

/** AST-54: WebP textures and store thumbnails decode through the ImageIO fallback. */
class WebpDecoderTest {
    private fun fixture(name: String) = File(javaClass.getResource("/webp/$name")!!.toURI())

    private fun r(b: java.nio.ByteBuffer, i: Int) = b.get(i).toInt() and 0xFF

    @Test
    fun WebpDecoder_LosslessFixtureDecodesToRgba() {
        val d = WebpDecoder.decode(fixture("sample_lossless.webp").readBytes(), flip = false)!!
        assertEquals(4, d.width)
        assertEquals(2, d.height)
        assertEquals(listOf(255, 0, 0, 255), (0..3).map { r(d.pixels, it) })
        assertEquals(listOf(0, 255, 0, 255), (0..3).map { r(d.pixels, 12 + it) })
        stbi_image_free(d.pixels)
    }

    @Test
    fun WebpDecoder_LossyFixtureDecodes() {
        val d = WebpDecoder.decode(fixture("sample_lossy.webp").readBytes(), flip = false)!!
        assertEquals(4, d.width)
        assertTrue(r(d.pixels, 0) > 200)
        stbi_image_free(d.pixels)
    }

    @Test
    fun TextureLoader_DecodeFromFileFallsBackToWebp() {
        val loader = TextureLoader { throw AssertionError("no GPU") }
        val data = loader.decodeFromFile(fixture("sample_lossless.webp").absolutePath)
        assertEquals(4, data.width)
        loader.discard(data)
    }

    @Test
    fun WebpDecoder_RejectsNonWebp() {
        assertFalse(WebpDecoder.isWebp(byteArrayOf(1, 2, 3)))
        assertNull(WebpDecoder.decode(ByteArray(32), flip = false))
    }
}
