package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.defaults.EngineRoot
import com.pafoid.skate.engine.assets.pack.PackBuilder
import com.pafoid.skate.engine.assets.pack.PackManifest
import com.pafoid.skate.engine.assets.pack.PackedStrings
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.assets.strings.StringTables
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.project.Project
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

class ProjectExporterTest {
    @TempDir
    lateinit var dir: File

    private fun project(): Project {
        File(dir, "Textures").mkdirs()
        File(dir, "Scenes").mkdirs()
        File(dir, "Textures/used.png").writeText("png")
        File(dir, "Textures/unused.png").writeText("png")
        val scene = File(dir, "Scenes/Main.scene")
        scene.writeText("""{"t":"Textures/used.png"}""")
        val file = File(dir, "Game.skateproject").also { it.writeText("{}") }
        return Project(name = "Game", projectPath = file.absolutePath, defaultScene = scene.absolutePath, scenesPath = listOf(scene.absolutePath))
    }

    @Test
    fun Export_PacksOnlyReferencedAssetsWritesManifestAndRunnableLayout() {
        val jar = File(dir, "fake-game.jar").also { it.writeText("jar") }
        val ok = ProjectExporter(mockk<LoggerService>(relaxed = true), launcherBuilder = TestLaunchers.unavailable) { GameJarSearch(jar, emptyList()) }.export(project())
        assertTrue(ok.success)

        val builds = File(dir, "Builds")
        val manifest = Serializer().json.decodeFromString(PackManifest.serializer(), File(builds, "manifest.json").readText())
        val paths = manifest.entries.map { it.path }
        assertTrue("Textures/used.png" in paths)
        assertFalse("Textures/unused.png" in paths)
        assertTrue(paths.none { it.startsWith("builds/") })

        val bin = File(builds, "game.bin").readBytes()
        val header = ByteBuffer.wrap(bin, 0, 4).int + 4
        assertTrue(PackBuilder.verify(bin.copyOfRange(header, bin.size), manifest).isEmpty())
        assertTrue(File(builds, "skate-game.jar").isFile)
        assertTrue(File(builds, "run-game.bat").readText().contains("java -jar skate-game.jar"))
    }

    @Test
    fun Export_FailsClearlyWhenGameJarIsMissing() {
        val result = ProjectExporter(mockk<LoggerService>(relaxed = true), launcherBuilder = TestLaunchers.fakeExe()) { GameJarSearch(null, emptyList()) }.export(project())
        assertEquals(ExportFailure.GAME_JAR_MISSING, result.failure)
        assertFalse(File(dir, "builds/game.bin").exists(), "fails before packing")
    }

    @Test
    fun Export_ReexportDoesNotPackPreviousBuild() {
        val jar = File(dir, "fake-game.jar").also { it.writeText("jar") }
        val exporter = ProjectExporter(mockk<LoggerService>(relaxed = true), launcherBuilder = TestLaunchers.fakeExe()) { GameJarSearch(jar, emptyList()) }
        val p = project()
        exporter.export(p); exporter.export(p)
        val m = Serializer().json.decodeFromString(PackManifest.serializer(), File(dir, "builds/manifest.json").readText())
        assertTrue(m.entries.none { it.path.contains("game.bin") || it.path.contains("manifest") })
    }

    /** Reads an exported game.bin the way GameMain does: header atlas, then the packed string tables. */
    private fun packedTables(builds: File): Map<String, ByteArray> {
        val bin = File(builds, "game.bin").readBytes()
        val header = ByteBuffer.wrap(bin, 0, 4).int + 4
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(4, header).toString(Charsets.UTF_8))
        val resolver = AssetsResolver(Serializer(), mockk(relaxed = true)).also { it.initialize(atlas, bin, header) }
        return resolver.readAll(PackedStrings::isTable)
    }

    private fun packedStrings(builds: File, locale: String): StringManager {
        val packed = packedTables(builds)
        return StringManager(mockk(relaxed = true), "en").also {
            assertTrue(it.addStrings(PackedStrings.source(packed)))
            it.setLocale(locale)
        }
    }

    @Test
    fun Export_ShipsGameStringsAndTheGameReadsThemInEnglishAndFrench() {
        val jar = File(dir, "fake-game.jar").also { it.writeText("jar") }
        val stringsDir = File(Assets.Strings.GAME_STRINGS)
        assertTrue(ProjectExporter(mockk<LoggerService>(relaxed = true), stringsDir, launcherBuilder = TestLaunchers.fakeExe()) { GameJarSearch(jar, emptyList()) }.export(project()).success)
        val builds = File(dir, "Builds")

        val manifest = Serializer().json.decodeFromString(PackManifest.serializer(), File(builds, "manifest.json").readText())
        val shipped = manifest.entries.map { it.path }.filter(PackedStrings::isTable)
        assertEquals(stringsDir.list { _, n -> n.endsWith(".properties") }!!.sorted().map { "strings/game/$it" }, shipped.sorted())

        for (locale in listOf("en", "fr")) {
            val expected = StringTables.merged(stringsDir, locale.takeIf { it != "en" })
            val strings = packedStrings(builds, locale)
            assertTrue(expected.isNotEmpty())
            expected.stringPropertyNames().forEach { key ->
                assertEquals(expected.getProperty(key), strings.getString(key), "$locale: $key")
            }
        }
        assertEquals("Paused", packedStrings(builds, "en").getString("pause.title"))
        assertNotEquals("Paused", packedStrings(builds, "fr").getString("pause.title"))
    }

    /**
     * By default the engine's tables come from [EngineRoot], not the working directory, where the installed
     * `skate` (run in the project's folder) found none and the pause menu showed raw keys.
     */
    @Test
    fun Export_ByDefault_ShipsTheEngineTablesFromTheEngineRoot() {
        val jar = File(dir, "fake-game.jar").also { it.writeText("jar") }
        val engineTables = File(EngineRoot.dir, Assets.Strings.GAME_STRINGS)
        val exporter = ProjectExporter(mockk<LoggerService>(relaxed = true), launcherBuilder = TestLaunchers.fakeExe()) {
            GameJarSearch(jar, emptyList())
        }
        assertTrue(exporter.export(project()).success)

        val shipped = manifestPaths(File(dir, "Builds")).filter(PackedStrings::isTable).sorted()
        val tables = engineTables.list { _, n -> n.endsWith(".properties") }!!.sorted()
        assertEquals(tables.map { "strings/game/$it" }, shipped)
        assertEquals("Paused", packedStrings(File(dir, "Builds"), "en").getString("pause.title"))
        assertEquals("Reprendre", packedStrings(File(dir, "Builds"), "fr").getString("pause.resume"))
    }

    @Test
    fun Export_ProjectStringTableOverridesTheEngineOne() {
        val jar = File(dir, "fake-game.jar").also { it.writeText("jar") }
        val engineStrings = File(dir, "engine-strings").also { it.mkdirs() }
        File(engineStrings, "hud.properties").writeText("pause.title=Engine")
        val p = project()
        File(dir, "strings/game").mkdirs()
        File(dir, "strings/game/hud.properties").writeText("pause.title=Project")
        assertTrue(ProjectExporter(mockk<LoggerService>(relaxed = true), engineStrings, launcherBuilder = TestLaunchers.fakeExe()) { GameJarSearch(jar, emptyList()) }.export(p, ExportOptions(onlyReferenced = false)).success)

        val manifest = Serializer().json.decodeFromString(PackManifest.serializer(), File(dir, "builds/manifest.json").readText())
        assertEquals(1, manifest.entries.count { it.path == "strings/game/hud.properties" })
        assertEquals("Project", packedStrings(File(dir, "Builds"), "en").getString("pause.title"))
    }

    @Test
    fun Export_WithoutGameStringsStillSucceeds() {
        val jar = File(dir, "fake-game.jar").also { it.writeText("jar") }
        assertTrue(ProjectExporter(mockk<LoggerService>(relaxed = true), File(dir, "none"), launcherBuilder = TestLaunchers.fakeExe()) { GameJarSearch(jar, emptyList()) }.export(project()).success)
        assertTrue(packedTables(File(dir, "Builds")).isEmpty())
    }

    private fun manifestPaths(builds: File): List<String> =
        Serializer().json.decodeFromString(PackManifest.serializer(), File(builds, "manifest.json").readText()).entries.map { it.path }

    /**
     * CI runners' temp folder is an 8.3 short path (`C:\Users\RUNNER~1\...`), so the project path the editor passes is
     * not canonical while the packed files are. A `..` segment gives the same mismatch on any machine.
     */
    @Test
    fun Export_NonCanonicalProjectPath_PacksProjectRelativePaths() {
        val p = project()
        File(dir, "detour").mkdirs()
        val viaDetour = File(dir, "detour/../Game.skateproject")
        val options = ExportOptions(target = ExportTarget.PACK_ONLY)
        assertTrue(ProjectExporter(mockk<LoggerService>(relaxed = true)).export(p.copy(projectPath = viaDetour.path), options).success)
        val paths = manifestPaths(File(dir, "Builds"))
        assertTrue("Textures/used.png" in paths && "Scenes/Main.scene" in paths, paths.toString())
        assertTrue(paths.none { it.startsWith("..") }, paths.toString())
    }

    @Test
    fun Export_PackOnlyTargetNeedsNoJarAndWritesNoLauncher() {
        val result = ProjectExporter(mockk<LoggerService>(relaxed = true), launcherBuilder = TestLaunchers.fakeExe()) { GameJarSearch(null, emptyList()) }.export(project(), ExportOptions(target = ExportTarget.PACK_ONLY))
        assertTrue(result.success)
        val builds = File(dir, "Builds")
        assertTrue(File(builds, "game.bin").isFile && File(builds, "manifest.json").isFile)
        assertFalse(File(builds, "skate-game.jar").exists())
        assertFalse(File(builds, "run-game.bat").exists())
        assertTrue(result.assetCount > 0 && result.packedBytes > 0)
    }

    @Test
    fun Export_ExcludedScenesAreLeftOutButTheDefaultSceneStays() {
        val p = project()
        File(dir, "Scenes/Extra.scene").writeText("{}")
        val excluded = setOf(File(dir, "Scenes/Extra.scene").absolutePath, p.defaultScene)
        val options = ExportOptions(target = ExportTarget.PACK_ONLY, excludedScenes = excluded)
        assertTrue(ProjectExporter(mockk<LoggerService>(relaxed = true)).export(p, options).success)
        val paths = manifestPaths(File(dir, "Builds"))
        assertTrue("Scenes/Main.scene" in paths)
        assertFalse("Scenes/Extra.scene" in paths)
    }

    @Test
    fun Export_WritesToACustomOutputFolderAndSkipsItWhenScanning() {
        val out = File(dir, "dist/win")
        val jar = File(dir, "fake-game.jar").also { it.writeText("jar") }
        val exporter = ProjectExporter(mockk<LoggerService>(relaxed = true), launcherBuilder = TestLaunchers.fakeExe()) { GameJarSearch(jar, emptyList()) }
        val options = ExportOptions(outputDir = out.path, onlyReferenced = false)
        assertTrue(exporter.export(project(), options).success)
        assertTrue(exporter.export(project(), options).success)
        assertTrue(File(out, "Game.exe").isFile)
        assertFalse(File(dir, "Builds").exists())
        assertTrue(manifestPaths(out).none { it.startsWith("dist/") })
    }

    @Test
    fun Export_RejectsTheProjectFolderAsOutput() {
        val p = project()
        val result = ProjectExporter(mockk<LoggerService>(relaxed = true), launcherBuilder = TestLaunchers.fakeExe()) { GameJarSearch(null, emptyList()) }
            .export(p, ExportOptions(target = ExportTarget.PACK_ONLY, outputDir = dir.path))
        assertEquals(ExportFailure.INVALID_OUTPUT, result.failure)
        assertFalse(File(dir, "game.bin").exists())
    }

    @Test
    fun Export_ReportsEveryStepInOrderWithGrowingProgress() {
        val jar = File(dir, "fake-game.jar").also { it.writeText("jar") }
        val seen = mutableListOf<ExportProgress>()
        assertTrue(ProjectExporter(mockk<LoggerService>(relaxed = true), launcherBuilder = TestLaunchers.fakeExe()) { GameJarSearch(jar, emptyList()) }.export(project()) { seen += it }.success)
        assertEquals(ExportStep.entries - ExportStep.ASSEMBLING_APK, seen.map { it.step }.distinct(), "the editor reports the APK step")
        val overall = seen.map { it.overall }
        assertEquals(overall.sorted(), overall, "progress never goes back")
        assertEquals(1f, overall.last())
        assertTrue(seen.any { it.step == ExportStep.PACKING && it.detail == "Scenes/Main.scene" })
    }

    @Test
    fun ExportProgress_OverallSpreadsStepsEvenly() {
        assertEquals(0f, ExportProgress(ExportStep.COLLECTING).overall)
        assertEquals(1.5f / ExportStep.DONE.ordinal, ExportProgress(ExportStep.PACKING, 0.5f).overall, 1e-6f)
        assertEquals(1f, ExportProgress(ExportStep.DONE).overall)
    }

    @Test
    fun SceneFiles_ListsProjectScenesButNotTheOutputFolder() {
        val p = project()
        File(dir, "Builds").mkdirs()
        File(dir, "builds/Old.scene").writeText("{}")
        val scenes = ProjectExporter(mockk<LoggerService>(relaxed = true)).sceneFiles(p).map { it.relativeTo(dir).invariantSeparatorsPath }
        assertEquals(listOf("Scenes/Main.scene"), scenes)
    }

    @Test
    fun Export_FailuresCarryATranslatableDetail() {
        val p = project()
        val invalid = ProjectExporter(mockk<LoggerService>(relaxed = true), launcherBuilder = TestLaunchers.fakeExe()) { GameJarSearch(null, emptyList()) }
            .export(p, ExportOptions(target = ExportTarget.PACK_ONLY, outputDir = dir.path))
        assertEquals(ExportDetail.OUTPUT_IS_PROJECT, invalid.detail)
        assertEquals(listOf(dir.path), invalid.detailArgs)
        assertEquals(ExportDetail.GAME_JAR_NOT_BUILT, ProjectExporter(mockk<LoggerService>(relaxed = true), launcherBuilder = TestLaunchers.fakeExe()) { GameJarSearch(null, emptyList()) }.export(p).detail)
    }

    @Test
    fun ExportDetail_EveryKeyIsTranslatedInEnglishAndFrench() {
        val editorStrings = File(com.pafoid.skate.engine.assets.Assets.Strings.EDITOR_STRINGS)
        for (locale in listOf(null, "fr")) {
            val table = com.pafoid.skate.engine.assets.strings.StringTables.merged(editorStrings, locale)
            ExportDetail.entries.forEach { assertTrue(table.containsKey(it.key), "${it.key} missing ($locale)") }
            ExportFailure.entries.forEach { assertTrue(table.containsKey("lbl.export.failure.${it.name.lowercase()}"), "$it ($locale)") }
        }
    }

    @Test
    fun Project_GraphicsBackendRoundTripsThroughTheProjectFile() {
        val p = project().apply { graphicsBackend = com.pafoid.skate.engine.render.rhi.GraphicsBackend.VULKAN }
        val serializer = Serializer()
        val text = serializer.encodeFile(com.pafoid.skate.engine.assets.serialization.FileKind.PROJECT, p)
        assertTrue(text.contains("\"graphicsBackend\": \"VULKAN\""), text)
        val loaded = serializer.decodeFile<Project>(com.pafoid.skate.engine.assets.serialization.FileKind.PROJECT, text)
        assertEquals(com.pafoid.skate.engine.render.rhi.GraphicsBackend.VULKAN, loaded.graphicsBackend)

        val json = serializer.json.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject
        val old = kotlinx.serialization.json.JsonObject(json - "graphicsBackend").toString()
        assertEquals(com.pafoid.skate.engine.render.rhi.GraphicsBackend.OPENGL,
            serializer.decodeFile<Project>(com.pafoid.skate.engine.assets.serialization.FileKind.PROJECT, old).graphicsBackend,
            "project files without the field open with OpenGL")
    }

    @Test
    fun Export_CarriesTheGraphicsBackendIntoSettingsManifestAndPackedProject() {
        val vulkan = com.pafoid.skate.engine.render.rhi.GraphicsBackend.VULKAN
        val p = project().apply { graphicsBackend = vulkan }
        File(p.projectPath).writeText(Serializer().encodeFile(com.pafoid.skate.engine.assets.serialization.FileKind.PROJECT, p))
        val builds = File(dir, "Builds").also { it.mkdirs() }
        // A player's earlier choice in this build folder is kept.
        File(builds, "game.settings.json").writeText("""{"locale":"fr"}""")

        val result = ProjectExporter(mockk<LoggerService>(relaxed = true)).export(p, ExportOptions(target = ExportTarget.PACK_ONLY))
        assertTrue(result.success)

        val settings = com.pafoid.skate.engine.ui.GameSettingsStore(File(builds, "game.settings.json"), mockk(relaxed = true)).settings
        assertEquals(vulkan, settings.graphicsBackend)
        assertEquals("fr", settings.locale)

        val manifest = Serializer().json.decodeFromString(PackManifest.serializer(), File(builds, "manifest.json").readText())
        assertEquals(vulkan, manifest.graphicsBackend)
        assertEquals(PackManifest.SCHEMA, manifest.schema)

        // The game reads the project from the pack before creating its window.
        val bin = File(builds, "game.bin").readBytes()
        val header = ByteBuffer.wrap(bin, 0, 4).int + 4
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(4, header).toString(Charsets.UTF_8))
        val resolver = AssetsResolver(Serializer(), mockk(relaxed = true)).also { it.initialize(atlas, bin, header) }
        val packed = Serializer().decodeFile<Project>(com.pafoid.skate.engine.assets.serialization.FileKind.PROJECT,
            resolver.resolveBytes("Game.skateproject")!!.toString(Charsets.UTF_8))
        assertEquals(vulkan, packed.graphicsBackend)
        assertEquals(vulkan, com.pafoid.skate.engine.render.rhi.GraphicsBackend.resolve(packed.graphicsBackend, settings.graphicsBackend, property = null))
    }

    @Test
    fun Export_DefaultProjectExportsOpenGl() {
        assertTrue(ProjectExporter(mockk<LoggerService>(relaxed = true)).export(project(), ExportOptions(target = ExportTarget.PACK_ONLY)).success)
        val settings = com.pafoid.skate.engine.ui.GameSettingsStore(File(dir, "builds/game.settings.json"), mockk(relaxed = true)).settings
        assertEquals(com.pafoid.skate.engine.render.rhi.GraphicsBackend.OPENGL, settings.graphicsBackend)
        assertEquals("en", settings.locale)
    }
}
