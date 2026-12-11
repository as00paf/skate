package com.pafoid.skate.engine.render.ui

import com.pafoid.skate.engine.assets.cooked.CookedFontFormat
import com.pafoid.skate.engine.assets.decode.FontFace
import com.pafoid.skate.engine.assets.decode.FontSource
import com.pafoid.skate.engine.assets.decode.PlatformDecoders
import com.pafoid.skate.engine.assets.pack.PackManifest
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.ui.FontImportSettings
import com.pafoid.skate.engine.ui.readFontImportSettings
import com.pafoid.skate.engine.utils.Atlas
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.AssetsResolver
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

/** GUI-31: the game's fonts load from the atlases baked at export, without a font rasterizer. */
class SdfFontCookedTest {
    @TempDir
    lateinit var dir: File

    private val project get() = File(dir, "Game")
    private val font = "Assets/Fonts/cooked_mono.ttf"
    private var previous: RhiDevice? = null
    private val opened = mutableListOf<File?>()

    @BeforeEach
    fun fakeDevice() {
        previous = RhiContext.device
        RhiContext.device = FakeRhiDevice()
    }

    @AfterEach
    fun restore() {
        RhiContext.device = previous
        PlatformDecoders.reset()
    }

    /** A font source that records what it was asked for and cannot rasterize anything. */
    private fun noRasterizer() {
        PlatformDecoders.fonts = object : FontSource {
            override fun open(file: File?, px: Int): FontFace {
                opened += file
                error("no font rasterizer in this game")
            }
        }
    }

    /** Exports the project with one font; returns the pack's asset paths, the project folder deleted. */
    private fun exportAndDeleteProject(): AssetPaths {
        File("assets/Fonts/VictorMono-Regular.ttf").copyTo(File(project, font).also { it.parentFile.mkdirs() })
        val file = File(project, "Game.skateproject").also { it.writeText("{}") }
        val packer = AssetsPacker(mockk<LoggerService>(relaxed = true), File(dir, "no-strings"))
        val game = Project(name = "Game", projectPath = file.absolutePath, defaultScene = "", scenesPath = emptyList())
        assertTrue(packer.pack(game, onlyReferenced = false))
        val builds = File(project, AssetsPacker.BUILDS_DIR)
        val bin = File(builds, AssetsPacker.BIN_FILE).readBytes()
        val manifest = Serializer().json.decodeFromString(PackManifest.serializer(), File(builds, "manifest.json").readText())
        assertTrue("$font.${CookedFontFormat.EXTENSION}" in manifest.entries.map { it.path })
        val header = ByteBuffer.wrap(bin, 0, 4).int + 4
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(4, header).toString(Charsets.UTF_8))
        project.deleteRecursively()
        val resolver = AssetsResolver(Serializer(), mockk(relaxed = true)).also { it.initialize(atlas, bin, header) }
        return AssetPaths().apply { pack = resolver }
    }

    @Test
    fun anExportedPacksFonts_LoadWithTheRasterizerFailing() {
        val expectedCustom = SdfFont.generate(File("assets/Fonts/VictorMono-Regular.ttf"), FontImportSettings())
        val expectedDefault = SdfFont.generate(null)
        val paths = exportAndDeleteProject()
        noRasterizer()

        // As Engine.loadFont does: the font file from the pack, with its import settings.
        val file = File(paths.localPath(font))
        assertTrue(file.isFile)
        val custom = SdfFont.create(file, readFontImportSettings(file))
        assertTrue(custom.measure("Skate", 24f) > 0f)
        assertArrayEquals(expectedCustom.distances, SdfFont.load(file, readFontImportSettings(file)).distances)

        // The default UI font, as the UI render system asks for it.
        val default = SdfFont.create(paths = paths)
        assertTrue(default.measure("Skate", 24f) > 0f)
        assertArrayEquals(expectedDefault.distances, SdfFont.load(null, paths = paths).distances)
        assertEquals(emptyList<File?>(), opened, "nothing was rasterized")
    }

    @Test
    fun withoutABakedAtlas_TheFontIsGenerated() {
        noRasterizer()
        val ttf = File(dir, "loose.ttf").also { File("assets/Fonts/VictorMono-Regular.ttf").copyTo(it) }
        assertFalse(runCatching { SdfFont.load(ttf) }.isSuccess, "the rasterizer is asked: there is nothing baked")
        assertFalse(runCatching { SdfFont.load(null, paths = AssetPaths()) }.isSuccess, "no pack: the default font is generated")
        assertEquals(listOf(ttf, null), opened)
    }

    @Test
    fun anUnreadableBakedAtlas_FallsBackToGenerating() {
        val ttf = File(dir, "font.ttf").also { File("assets/Fonts/VictorMono-Regular.ttf").copyTo(it) }
        File(CookedFontFormat.cookedPath(ttf.path)).writeBytes(byteArrayOf(1, 2, 3))
        val data = SdfFont.load(ttf, FontImportSettings(basePx = 24, atlasWidth = 512))
        assertEquals(512, data.width)
        assertTrue(data.glyphs.isNotEmpty())
    }
}
