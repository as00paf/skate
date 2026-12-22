package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.assets.cooked.CookCache
import com.pafoid.skate.engine.assets.cooked.ImportCache
import com.pafoid.skate.engine.assets.cooked.TextureCooker
import com.pafoid.skate.engine.assets.loaders.GltfFixture
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.project.Project
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** Export cooks textures, models and fonts through the project's ImportCache, with unchanged output. */
class ImportCacheExportTest {
    @TempDir
    lateinit var dir: File

    private val project get() = File(dir, "Game")
    private val builds get() = File(project, AssetsPacker.BUILDS_DIR)
    private val table get() = File(project, "Assets/Models/table")

    private class Pack(val bin: ByteArray, val manifest: String)

    private val game get() = Project(
        name = "Game",
        projectPath = File(project, "Game.skateproject").absolutePath,
        defaultScene = "",
        scenesPath = emptyList(),
    )

    private fun memoryTier() =
        CookCache<Map<TextureCooker.Format, ByteArray>>(Long.MAX_VALUE) { m -> m.values.sumOf { it.size.toLong() } }

    private fun entries(suffix: String) =
        File(project, ImportCache.DIR).walkTopDown().filter { it.isFile && it.name.endsWith(suffix) }

    @BeforeEach
    fun setUp() {
        listOf("a", "b").forEachIndexed { i, name ->
            val image = BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB)
            for (y in 0 until 8) for (x in 0 until 8) {
                image.setRGB(x, y, if ((x + y) % 2 == 0) -1 else 0xFF000000.toInt() or i)
            }
            ImageIO.write(image, "png", File(project, "Assets/Textures/$name.png").also { it.parentFile.mkdirs() })
        }
        File("assets/Models/Foliage/tree_pine_lod0.glb").copyTo(File(project, "Assets/Models/tree.glb"))
        GltfFixture.write(table, "table", "textures/table_diff_1k.png")
        File("assets/Fonts/VictorMono-Regular.ttf").copyTo(File(project, "Assets/Fonts/mono.ttf"))
        File(project, "Game.skateproject").writeText("{}")
    }

    /** A fresh in-memory tier each time, as a new editor or CLI process has. */
    private fun export(disk: ImportCache?): Pack {
        val logger = mockk<LoggerService>(relaxed = true)
        val packer = AssetsPacker(logger, File(dir, "no-strings"), textureCache = memoryTier(), importCache = { disk })
        assertTrue(packer.pack(game, onlyReferenced = false))
        val bin = File(builds, AssetsPacker.BIN_FILE).readBytes()
        return Pack(bin, File(builds, AssetsPacker.MANIFEST_FILE).readText())
    }

    private fun assertSamePack(expected: Pack, actual: Pack, what: String) {
        assertEquals(expected.manifest, actual.manifest, what)
        assertArrayEquals(expected.bin, actual.bin, what)
    }

    @Test
    fun ColdAndWarmCacheExports_AreByteEqualToAnUncachedExport() {
        val uncached = export(disk = null)
        val cold = ImportCache(project.canonicalFile)
        assertSamePack(uncached, export(cold), "cold cache")
        assertEquals(0, cold.hits)
        assertTrue(cold.misses >= 7, "2 textures, engine icon and splash, 2 models, 1 font: ${cold.misses}")

        val warm = ImportCache(project.canonicalFile)
        assertSamePack(uncached, export(warm), "warm cache")
        assertEquals(0, warm.misses, "a re-export cooks nothing")
        assertEquals(cold.misses, warm.hits)
    }

    @Test
    fun WarmExport_RecooksOnlyWhatChanged_IncludingAGltfBuffer() {
        export(ImportCache(project.canonicalFile))
        File(table, "table.bin").appendBytes(byteArrayOf(0))
        File(project, "Assets/Textures/a.png").appendBytes(byteArrayOf(0))
        val warm = ImportCache(project.canonicalFile)
        val cached = export(warm)
        assertEquals(2, warm.misses, "the edited buffer and texture only")
        assertSamePack(export(disk = null), cached, "after edits")
    }

    @Test
    fun CorruptEntry_IsRecooked_AndThePackIsUnchanged() {
        val uncached = export(disk = null)
        val cold = ImportCache(project.canonicalFile)
        export(cold)
        entries(".skmodel").forEach { it.writeText("garbage") }
        entries(".etc2.ktx2").forEach { it.writeText("garbage") }
        val warm = ImportCache(project.canonicalFile)
        assertSamePack(uncached, export(warm), "corrupt entries")
        assertTrue(warm.misses >= 6, "models and textures cooked again: ${warm.misses}")
    }

    @Test
    fun DefaultPacker_KeepsTheCacheInTheProjectsHiddenFolder_NotInThePack() {
        val packer = AssetsPacker(mockk<LoggerService>(relaxed = true), File(dir, "no-strings"))
        assertTrue(packer.pack(game, onlyReferenced = false))
        assertTrue(File(project, "${ImportCache.DIR}/${ImportCache.INDEX_FILE}").isFile)
        assertTrue(packer.lastManifest?.entries.orEmpty().none { it.path.startsWith(".skate") })
    }
}
