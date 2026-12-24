package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.assets.cooked.CookCache
import com.pafoid.skate.engine.assets.cooked.TextureCooker
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.meta.TextureFilter
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** The texture cook cache follows the source bytes and the settings that change cooked output, not the GUID. */
class TextureCookCacheExportTest {
    @TempDir
    lateinit var dir: File

    private val project get() = File(dir, "Game")
    private val cache = CookCache<Map<TextureCooker.Format, ByteArray>>(Long.MAX_VALUE) { m -> m.values.sumOf { it.size.toLong() } }
    private val textures = (0 until 3).map { "Assets/Textures/t$it.png" }

    private fun setUp() {
        textures.forEachIndexed { i, path ->
            val image = BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB)
            for (y in 0 until 8) for (x in 0 until 8) image.setRGB(x, y, if ((x + y) % 2 == 0) -1 else 0xFF000000.toInt() or i) // distinct bytes per texture
            val file = File(project, path).also { it.parentFile.mkdirs() }
            ImageIO.write(image, "png", file)
            writeMeta(file, TextureImportSettings())
        }
        File(project, "Game.skateproject").writeText("{}")
    }

    private fun writeMeta(file: File, settings: TextureImportSettings) =
        AssetMeta.write(file, settings.applyTo(AssetMeta(guid = AssetId.generate(), importer = "texture")))

    private fun export(): List<String> {
        val packer = AssetsPacker(mockk<LoggerService>(relaxed = true), File(dir, "no-strings"), textureCache = cache)
        val game = Project(name = "Game", projectPath = File(project, "Game.skateproject").absolutePath, defaultScene = "", scenesPath = emptyList())
        assertTrue(packer.pack(game, onlyReferenced = false))
        return packer.lastManifest.orFail().entries.map { it.path }
    }

    @Test
    fun ReExport_WithNewGuidsAndSamplerOnlyChanges_HitsTheCache() {
        setUp()
        val first = export()
        val cooked = cache.misses // ours plus the engine icon and splash
        assertTrue(cooked >= 3)
        assertEquals(0, cache.hits)
        textures.forEach { writeMeta(File(project, it), TextureImportSettings(filter = TextureFilter.POINT)) }

        val second = export()
        assertEquals(cooked, cache.misses, "new GUIDs and a filter change cook nothing")
        assertEquals(cooked, cache.hits)
        assertEquals(first.filter { it.endsWith(".ktx2") }, second.filter { it.endsWith(".ktx2") })
        textures.forEach { t -> TextureCooker.Format.entries.forEach { assertTrue(TextureCooker.cookedPath(t, it) in second, "$t $it") } }
    }

    @Test
    fun ReExport_AfterAnSrgbChangeOrNewPixels_CooksThatTextureOnly() {
        setUp()
        export()
        val cooked = cache.misses
        writeMeta(File(project, textures[0]), TextureImportSettings(srgb = true))
        File(project, textures[1]).appendBytes(byteArrayOf(0)) // trailing bytes after IEND: still a valid PNG, new content
        export()
        assertEquals(cooked + 2, cache.misses)
        assertEquals(cooked - 2, cache.hits)
    }
}
