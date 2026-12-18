package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.pack.PackManifest
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.project.Project
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * An export leaves no `.meta` in the root's `docs/` or beside the project's `game.settings.json`,
 * and packs neither.
 */
class NonAssetFilesExportTest {
    @TempDir
    lateinit var dir: File

    /** Outside the project, so the game jar is not scanned. */
    @TempDir
    lateinit var tools: File

    private fun file(path: String, text: String = "x") =
        File(dir, path).also { it.parentFile.mkdirs(); it.writeText(text) }

    private val nonAssets = listOf(
        "docs/design.md", "docs/shots/hud.png", "Docs/notes.markdown", "game.settings.json", "GAME.md", "batch.jsonl",
    )

    private fun project(): Project {
        nonAssets.forEach { file(it, if (it.endsWith(".json")) "{}" else "x") }
        file("Assets/Textures/used.png", "png")
        file("Assets/docs/poster.png", "png")
        val scene = file("Scenes/Main.scene", """{"t":"Assets/Textures/used.png","p":"Assets/docs/poster.png"}""")
        val projectFile = file("Game.skateproject", "{}")
        return Project(
            name = "Game", projectPath = projectFile.absolutePath, defaultScene = scene.absolutePath,
            scenesPath = listOf(scene.absolutePath),
        )
    }

    /** Every `.meta` under [dir], outside the build output. */
    private fun sidecars(): Set<String> = dir.walkTopDown().onEnter { it.name != "Builds" }
        .filter { it.isFile && AssetMeta.isSidecar(it) }
        .map { it.relativeTo(dir).invariantSeparatorsPath }.toSet()

    @Test
    fun Export_WritesNoMetaBesideNonAssetFiles() {
        val p = project()
        val jar = File(tools, "fake-game.jar").also { it.writeText("jar") }
        val logger = mockk<LoggerService>(relaxed = true)
        val exporter = ProjectExporter(logger, launcherBuilder = TestLaunchers.unavailable) {
            GameJarSearch(jar, emptyList())
        }
        val result = exporter.export(p)

        assertTrue(result.success, result.toString())
        val metas = sidecars()
        nonAssets.forEach { assertFalse(AssetMeta.sidecarOf(File(dir, it)).exists(), "$it got a .meta: $metas") }
        assertEquals(
            setOf("Assets/Textures/used.png.meta", "Assets/docs/poster.png.meta", "Scenes/Main.scene.meta"),
            metas,
        )
        val manifestJson = File(dir, "Builds/manifest.json").readText()
        val manifest = Serializer().json.decodeFromString(PackManifest.serializer(), manifestJson)
        val packed = manifest.entries.map { it.path }
        nonAssets.forEach { assertFalse(it in packed, "$it was packed: $packed") }
        assertTrue("Assets/docs/poster.png" in packed, "$packed")
    }

    @Test
    fun Scan_RegistersNoNonAssetFile() {
        project()
        val registry = AssetRegistry(dir).also { it.scan() }

        nonAssets.forEach { assertNull(registry.resolve(it), it) }
        assertNotNull(registry.resolve("Assets/docs/poster.png"), "a docs/ folder below the root is content")
    }

    @Test
    fun FullPack_HasNoNonAssetFile() {
        val files = AssetsPacker(LoggerService()).selectFiles(project(), onlyReferenced = false)
            .map { it.relativeTo(dir).invariantSeparatorsPath }

        nonAssets.forEach { assertFalse(it in files, "$it: $files") }
        assertTrue("Game.skateproject" in files, "$files")
        assertTrue("Assets/docs/poster.png" in files, "$files")
    }

    @Test
    fun NonAssetRules_RootOnlyWhereTheyShouldBe() {
        assertTrue(AssetRegistry.isRootNonAssetDir(File(dir, "Docs"), dir))
        assertFalse(AssetRegistry.isRootNonAssetDir(File(dir, "Assets/docs"), dir))
        assertTrue(AssetRegistry.isNeverPacked(File(dir, "game.settings.json"), dir))
        assertFalse(AssetRegistry.isNeverPacked(File(dir, "Assets/Data/game.settings.json"), dir))
        val nestedDoc = File(dir, "Assets/Deep/notes.md")
        assertFalse(AssetRegistry.isNonAssetFile(nestedDoc, dir), "only the root's docs are filtered")
        assertTrue(AssetRegistry.isNonAssetFile(File(dir, "Game.skateproject"), dir))
        assertFalse(AssetRegistry.isNeverPacked(File(dir, "Game.skateproject"), dir))
    }
}
