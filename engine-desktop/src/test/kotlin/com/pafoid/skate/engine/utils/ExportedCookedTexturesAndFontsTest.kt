package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.cooked.CookedFontFormat
import com.pafoid.skate.engine.assets.cooked.CookedFonts
import com.pafoid.skate.engine.assets.loaders.BlockFormatRhiDevice
import com.pafoid.skate.engine.assets.loaders.TextureLoader
import com.pafoid.skate.engine.assets.pack.PackManifest
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.rhi.BlockFormat
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.ui.SdfFont
import com.pafoid.skate.engine.ui.FontImportSettings
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.io.File
import java.nio.ByteBuffer
import javax.imageio.ImageIO

class ExportedCookedTexturesAndFontsTest {
    @TempDir
    lateinit var dir: File

    private val project get() = File(dir, "Game")
    private var previous: RhiDevice? = null

    private val texture = "Assets/Textures/cooked_grid.png"
    private val font = "Assets/Fonts/cooked_mono.ttf"

    @BeforeEach
    fun fakeDevice() {
        previous = RhiContext.device
        RhiContext.device = FakeRhiDevice()
    }

    @AfterEach
    fun restoreDevice() {
        RhiContext.device = previous
    }

    private class Exported(val atlas: Atlas, val bin: ByteArray, val header: Int, val entries: List<String>)

    private fun export(cookTextures: Boolean = true): Exported {
        val image = BufferedImage(16, 8, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until 8) for (x in 0 until 16) image.setRGB(x, y, if ((x + y) % 2 == 0) -1 else 0xFF000000.toInt())
        ImageIO.write(image, "png", File(project, texture).also { it.parentFile.mkdirs() })
        File("assets/Fonts/VictorMono-Regular.ttf").copyTo(File(project, font))
        val file = File(project, "Game.skateproject").also { it.writeText("{}") }
        val packer = AssetsPacker(mockk<LoggerService>(relaxed = true), File(dir, "no-strings"))
        val game = Project(name = "Game", projectPath = file.absolutePath, defaultScene = "", scenesPath = emptyList())
        assertTrue(packer.pack(game, onlyReferenced = false, cookTextures = cookTextures))
        val builds = File(project, AssetsPacker.BUILDS_DIR)
        val bin = File(builds, AssetsPacker.BIN_FILE).readBytes()
        val manifest = Serializer().json.decodeFromString(PackManifest.serializer(), File(builds, "manifest.json").readText())
        val header = ByteBuffer.wrap(bin, 0, 4).int + 4
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(4, header).toString(Charsets.UTF_8))
        return Exported(atlas, bin, header, manifest.entries.map { it.path })
    }

    private fun resolver(e: Exported) = AssetsResolver(Serializer(), mockk(relaxed = true)).also { it.initialize(e.atlas, e.bin, e.header) }

    @Test
    fun Export_PacksCookedTexturesBakedFontsAndTheDefaultFont() {
        val packed = export().entries
        listOf("$texture.ktx2", "$texture.etc2.ktx2", "$font.sdffont", CookedFontFormat.DEFAULT_PATH).forEach { assertTrue(it in packed, "$it missing from $packed") }
        project.deleteRecursively()
        assertFalse(export(cookTextures = false).entries.any { it.endsWith(".ktx2") }, "texture cooking can be turned off")
    }

    @Test
    fun PackWithOnlyTheCookedTexture_LoadsItThroughTheDesktopFallback() {
        val exported = export()
        project.deleteRecursively()
        exported.atlas.remove("png")
        val paths = AssetPaths().apply { pack = resolver(exported) }

        val data = TextureLoader().decodeFromFile(paths.localPath(texture))
        assertEquals(16 to 8, data.width to data.height)
        assertEquals(255, data.pixels.get(0).toInt() and 0xFF, "white first texel")
        assertEquals(0, data.pixels.get(4).toInt() and 0xFF, "black second texel")

        val assets = AssetsManager(Serializer(paths), mockk<LoggerService>(relaxed = true))
        assets.assetsResolver.initialize(exported.atlas, exported.bin, exported.header)
        assertEquals(16, assets.resolveTexture(texture).orFail().width)
    }

    @Test
    fun PackWithOnlyTheEtc2Texture_LoadsItThroughTheDesktopFallback() {
        val exported = export()
        project.deleteRecursively()
        exported.atlas.remove("png")
        exported.atlas["ktx2"] = exported.atlas.getValue("ktx2").filter { it.path.endsWith(".etc2.ktx2") }
        assertTrue("$texture.etc2.ktx2" in exported.atlas.getValue("ktx2").map { it.path })
        val paths = AssetPaths().apply { pack = resolver(exported) }

        val data = TextureLoader().decodeFromFile(paths.localPath(texture))
        assertEquals(16 to 8, data.width to data.height)
        assertEquals(255, data.pixels.get(0).toInt() and 0xFF, "white first texel")
        assertEquals(0, data.pixels.get(4).toInt() and 0xFF, "black second texel")

        val assets = AssetsManager(Serializer(paths), mockk<LoggerService>(relaxed = true))
        assets.assetsResolver.initialize(exported.atlas, exported.bin, exported.header)
        assertEquals(16, assets.resolveTexture(texture).orFail().width)
    }

    @Test
    fun BlockFormatDevice_LoadsThePackedCookedFileInItsFormat_EvenWithThePngPacked() {
        val exported = export()
        project.deleteRecursively()
        for ((formats, expected) in listOf(
            setOf(BlockFormat.ASTC_4X4, BlockFormat.ETC2_RGB8, BlockFormat.ETC2_RGBA8) to BlockFormat.ASTC_4X4,
            setOf(BlockFormat.ETC2_RGB8, BlockFormat.ETC2_RGBA8) to BlockFormat.ETC2_RGB8,
        )) {
            val device = BlockFormatRhiDevice(formats)
            RhiContext.device = device
            val assets = AssetsManager(Serializer(AssetPaths().apply { pack = resolver(exported) }), mockk<LoggerService>(relaxed = true))
            assets.assetsResolver.initialize(exported.atlas, exported.bin, exported.header)
            assertEquals(16, assets.resolveTexture(texture).orFail().width)
            val rhi = device.textures.single()
            assertEquals(expected, rhi.desc.blocks)
            assertEquals(rhi.desc.mipLevels, rhi.blockUploads.size)
            assertTrue(rhi.inner.uploads.isEmpty(), "no RGBA8 upload")
        }
    }

    @Test
    fun BakedFonts_AreTheAtlasesTheEditorGenerates() {
        val exported = export()
        val source = File(project, font)
        val expected = SdfFont.generate(source, FontImportSettings())
        project.deleteRecursively()
        val paths = AssetPaths().apply { pack = resolver(exported) }

        val baked = CookedFonts.readFile(paths.localPath(font)).orFail()
        assertArrayEquals(expected.distances, baked.distances)
        assertEquals(expected.glyphs.keys, baked.glyphs.keys)
        assertArrayEquals(SdfFont.generate(null).distances, CookedFonts.readDefault(paths).orFail().distances)
    }
}
