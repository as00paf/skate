package com.pafoid.skate.engine.assets.cooked

import com.pafoid.skate.engine.assets.loaders.TextureLoader
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.io.File
import java.nio.ByteBuffer
import javax.imageio.ImageIO
import kotlin.math.abs

class TextureCookerTest {
    @TempDir
    lateinit var dir: File

    private fun png(name: String, w: Int = 32, h: Int = 16): File {
        val image = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until h) for (x in 0 until w) image.setRGB(x, y, (255 shl 24) or ((x * 8) shl 16) or ((y * 16) shl 8) or 64)
        return File(dir, name).also { ImageIO.write(image, "png", it) }
    }

    private fun texel(pixels: ByteBuffer, w: Int, x: Int, y: Int) = IntArray(4) { pixels.get((y * w + x) * 4 + it).toInt() and 0xFF }

    @Test
    fun Cook_WritesTheMipChainInTheSettingsFormat() {
        val file = png("a.png")
        val linear = Ktx2.decode(TextureCooker.cook(file, TextureImportSettings()).orFail())
        assertEquals(Ktx2.ASTC_4x4_UNORM, linear.vkFormat)
        assertEquals(6, linear.levels.size, "32x16 down to 1x1")
        val srgb = Ktx2.decode(TextureCooker.cook(file, TextureImportSettings(srgb = true, mipmaps = false)).orFail())
        assertEquals(Ktx2.ASTC_4x4_SRGB, srgb.vkFormat)
        assertEquals(1, srgb.levels.size)
    }

    @Test
    fun CookAll_WritesAstcAndEtc2WithTheSameMipChain() {
        val cooked = TextureCooker.cookAll(png("f.png"), TextureImportSettings(srgb = true)).orFail()
        assertEquals(setOf(TextureCooker.Format.ASTC, TextureCooker.Format.ETC2), cooked.keys)
        val astc = Ktx2.decode(cooked.getValue(TextureCooker.Format.ASTC))
        val etc2 = Ktx2.decode(cooked.getValue(TextureCooker.Format.ETC2))
        assertEquals(Ktx2.ASTC_4x4_SRGB, astc.vkFormat)
        assertEquals(Ktx2.ETC2_RGB8_SRGB, etc2.vkFormat, "an opaque image is ETC2 RGB8")
        assertEquals(astc.levels.size, etc2.levels.size)
        assertEquals(6, etc2.levels.size)
    }

    @Test
    fun CookAll_UsesEtc2Rgba8_ForTranslucentImages() {
        val rgba = ByteArray(8 * 8 * 4) { if (it % 4 == 3) 128.toByte() else 50 }
        val etc2 = Ktx2.decode(TextureCooker.cook(rgba, 8, 8, TextureImportSettings(), TextureCooker.Format.ETC2))
        assertEquals(Ktx2.ETC2_RGBA8_UNORM, etc2.vkFormat)
        val decoded = TextureCooker.decode(TextureCooker.cook(rgba, 8, 8, TextureImportSettings(), TextureCooker.Format.ETC2))
        assertEquals(128, decoded.rgba[3].toInt() and 0xFF, "constant alpha is exact")
    }

    @Test
    fun Paths_AndThePick() {
        assertEquals("a/b.png.ktx2", TextureCooker.cookedPath("a/b.png"))
        assertEquals("a/b.png.etc2.ktx2", TextureCooker.cookedPath("a/b.png", TextureCooker.Format.ETC2))
        assertEquals(listOf("b.png.ktx2", "b.png.etc2.ktx2"), TextureCooker.cookedPaths("b.png"))
        assertEquals(TextureCooker.Format.ASTC, TextureCooker.pick(supportsAstc = true))
        assertEquals(TextureCooker.Format.ETC2, TextureCooker.pick(supportsAstc = false))
        assertEquals("b.png.etc2.ktx2", TextureCooker.cookedPathFor("b.png", supportsAstc = false))
    }

    @Test
    fun Loader_FallsBackToTheEtc2Companion_WhenImageAndAstcAreMissing() {
        val file = png("g.png")
        val etc2 = TextureCooker.cookAll(file, TextureImportSettings()).orFail().getValue(TextureCooker.Format.ETC2)
        File(TextureCooker.cookedPath(file.path, TextureCooker.Format.ETC2)).writeBytes(etc2)
        val loader = TextureLoader()
        val source = loader.decodeFromFile(file.path)
        file.delete()

        val fallback = loader.decodeFromFile(file.path)
        assertEquals(32 to 16, fallback.width to fallback.height)
        var error = 0
        for (i in 0 until 32 * 16 * 4) error += abs((source.pixels.get(i).toInt() and 0xFF) - (fallback.pixels.get(i).toInt() and 0xFF))
        assertTrue(error / (32 * 16 * 4.0) < 4.0, "mean error ${error / (32 * 16 * 4.0)}")
        loader.discard(source)
        loader.discard(fallback)
    }

    @Test
    fun Cook_IsNullForAFileThatIsNoImage() {
        assertEquals(null, TextureCooker.cook(File(dir, "b.png").apply { writeText("nope") }))
    }

    @Test
    fun Halve_AveragesEachTwoByTwo() {
        val rgba = byteArrayOf(0, 0, 0, 0, 100, 100, 100, 100, 50, 50, 50, 50, 10, 10, 10, 10)
        assertEquals(listOf(40, 40, 40, 40), TextureCooker.halve(rgba, 2, 2).map { it.toInt() and 0xFF })
        assertEquals(4, TextureCooker.halve(ByteArray(4 * 3), 3, 1).size, "odd sizes round down, not below 1")
    }

    @Test
    fun Loader_FallsBackToTheCookedCompanion_WhenTheImageIsMissing() {
        val file = png("c.png")
        val cooked = File(TextureCooker.cookedPath(file.path)).apply {
            writeBytes(TextureCooker.cook(file, TextureImportSettings(srgb = true)).orFail())
        }
        val loader = TextureLoader()
        val source = loader.decodeFromFile(file.path)
        file.delete()

        val fallback = loader.decodeFromFile(file.path)
        assertEquals(32 to 16, fallback.width to fallback.height)
        var error = 0
        for (i in 0 until 32 * 16 * 4) error += abs((source.pixels.get(i).toInt() and 0xFF) - (fallback.pixels.get(i).toInt() and 0xFF))
        assertTrue(error / (32 * 16 * 4.0) < 4.0, "mean error ${error / (32 * 16 * 4.0)}")
        assertEquals(32 to 16, loader.decodeFromFile(cooked.path).let { it.width to it.height }, "a .ktx2 path decodes too")
        loader.discard(source)
        loader.discard(fallback)
    }

    @Test
    fun Loader_PrefersThePresentImage() {
        val file = png("d.png", 8, 8)
        File(TextureCooker.cookedPath(file.path)).writeBytes(TextureCooker.cook(png("other.png", 4, 4)).orFail())
        assertEquals(8, TextureLoader().decodeFromFile(file.path).width)
    }

    @Test
    fun Loader_DecodesCookedBytesInMemory_WithTheirFormat() {
        val bytes = TextureCooker.cook(png("e.png"), TextureImportSettings(srgb = true, mipmaps = false)).orFail()
        val buffer = ByteBuffer.allocateDirect(bytes.size).put(bytes).flip()
        val data = TextureLoader().decodeFromMemory(buffer, flipOnLoad = true)
        assertEquals(32, data.width)
        assertTrue(data.settings.srgb)
        assertFalse(data.settings.mipmaps)
        assertTrue(texel(data.pixels, 32, 0, 15)[1] < 16)
    }
}
