package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.assets.attribution.AttributionLedger
import com.pafoid.skate.engine.assets.attribution.LedgerEntry
import com.pafoid.skate.engine.assets.attribution.LedgerLicense
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.pack.EmbeddedPack
import com.pafoid.skate.engine.assets.pack.PackBuilder
import com.pafoid.skate.engine.assets.pack.PackManifest
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.ui.GAME_SETTINGS_FILE_NAME
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class ProjectExporterSingleJarTest {
    @TempDir
    lateinit var dir: File

    private val builds by lazy { File(dir, "builds") }

    private fun project(): Project {
        File(dir, "Textures").mkdirs()
        File(dir, "Scenes").mkdirs()
        File(dir, "Textures/used.png").writeText("png")
        val scene = File(dir, "Scenes/Main.scene").apply { writeText("""{"t":"Textures/used.png"}""") }
        val file = File(dir, "Game.skateproject").also { it.writeText("{}") }
        return Project(name = "Game", projectPath = file.absolutePath, defaultScene = scene.absolutePath, scenesPath = listOf(scene.absolutePath))
    }

    private val gameJar by lazy {
        File(dir, "skate-game.jar").also { f ->
            ZipOutputStream(f.outputStream()).use { zip -> zip.putNextEntry(ZipEntry("Main.class")); zip.write(ByteArray(64) { 3 }); zip.closeEntry() }
        }
    }

    private fun exporter(launchers: LauncherBuilder = TestLaunchers.unavailable) =
        ProjectExporter(mockk<LoggerService>(relaxed = true), File(dir, "no-strings"), launcherBuilder = launchers) { GameJarSearch(gameJar, emptyList()) }

    private val singleJar = ExportOptions(launcher = GameLauncher.JAR, embedPack = true)

    private fun names(folder: File) = folder.listFiles().orFail().map { it.name }.sorted()

    @Test
    fun Export_JarLauncherWithEmbeddedPackWritesOneJar() {
        val result = exporter().export(project(), singleJar)

        assertTrue(result.success, "$result")
        assertEquals(listOf("Game.jar"), names(builds))
        val jar = File(builds, "Game.jar")
        assertEquals(jar, result.launcher)
        ZipFile(jar).use { zip ->
            assertTrue(zip.getEntry("Main.class") != null, "the game's own classes stay")
            assertEquals(ZipEntry.STORED, zip.getEntry(EmbeddedPack.BIN).method)
            assertTrue(zip.getEntry(EmbeddedPack.SETTINGS) != null)
            assertTrue(zip.getEntry(EmbeddedPack.CREDITS) == null, "no credits needed")
        }
        val manifestText = EmbeddedPack.entry(jar, EmbeddedPack.MANIFEST).orFail().toString(Charsets.UTF_8)
        val manifest = Serializer().json.decodeFromString(PackManifest.serializer(), manifestText)
        assertTrue("Textures/used.png" in manifest.entries.map { it.path })
        val index = EmbeddedPack.index(jar).orFail()
        assertFalse(index.debug)
        EmbeddedPack.open(jar, index).use { source ->
            val bin = source.read(0, source.size.toInt())
            val header = ByteBuffer.wrap(bin, 0, 4).int + 4
            assertTrue(PackBuilder.verify(bin.copyOfRange(header, bin.size), manifest).isEmpty())
        }
    }

    @Test
    fun Export_SwitchingLayoutsRemovesTheOtherLayoutsFiles() {
        val p = project()
        assertTrue(exporter().export(p, ExportOptions(launcher = GameLauncher.JAR)).success)
        assertTrue(File(builds, AssetsPacker.BIN_FILE).isFile && File(builds, ProjectExporter.LAUNCHER).isFile)

        assertTrue(exporter().export(p, singleJar).success)
        assertEquals(listOf("Game.jar"), names(builds), "no loose pack, settings or run-game.bat is left to shadow the jar")

        assertTrue(exporter().export(p, ExportOptions(launcher = GameLauncher.JAR)).success)
        assertFalse(File(builds, "Game.jar").exists(), "the old single jar would start with stale data")
        assertTrue(File(builds, AssetsPacker.BIN_FILE).isFile)
    }

    @Test
    fun Export_CreditsGoInsideTheJarOnly() {
        val p = project()
        val texture = File(dir, "Textures/used.png")
        AssetMeta.write(texture, AssetMeta(guid = AssetId(TEX_ID)))
        AttributionLedger.save(dir, AttributionLedger(entries = listOf(LedgerEntry(
            assetIds = listOf(TEX_ID), provider = "test", sourceId = "1", title = "Brick Texture", sourceUrl = "https://example.org/brick",
            license = LedgerLicense("CC0-1.0"), retrievedAt = "2026-12-05",
        ))))
        File(builds, ProjectExporter.CREDITS_FILE).apply { parentFile.mkdirs(); writeText("stale") }

        assertTrue(exporter().export(p, singleJar).success)

        assertFalse(File(builds, ProjectExporter.CREDITS_FILE).exists())
        val credits = EmbeddedPack.entry(File(builds, "Game.jar"), EmbeddedPack.CREDITS).orFail()
            .toString(Charsets.UTF_8)
        assertTrue("Brick Texture" in credits, credits)
    }

    @Test
    fun Export_DebugSingleJarCarriesTheDebugFlagAndAConsoleLauncher() {
        assertTrue(exporter().export(project(), singleJar.copy(mode = BuildMode.DEBUG)).success)

        assertTrue(EmbeddedPack.index(File(builds, "Game.jar")).orFail().debug)
        assertTrue(File(builds, ProjectExporter.DEBUG_LAUNCHER).readText().contains("java -jar \"Game.jar\""))
        assertTrue(File(builds, AssetsPacker.REPORT_FILE).isFile, "debug builds keep the packed-file report")
        assertEquals(listOf("Game.jar", AssetsPacker.REPORT_FILE, ProjectExporter.DEBUG_LAUNCHER).sorted(), names(builds))
    }

    @Test
    fun Export_ExeLauncherGetsTheJarWithThePackInside() {
        val calls = mutableListOf<LauncherRequest>()
        val result = exporter(TestLaunchers.fakeExe(calls)).export(project(), ExportOptions(embedPack = true))

        assertTrue(result.success, "$result")
        assertTrue(calls.single().embeddedPack)
        assertTrue(EmbeddedPack.index(File(builds, "${JPackageLauncher.APP_DIR}/${ProjectExporter.GAME_JAR}")) != null)
        assertFalse(File(builds, AssetsPacker.BIN_FILE).exists())
        assertFalse(File(builds, GAME_SETTINGS_FILE_NAME).exists())
        assertFalse(File(builds, ProjectExporter.EMBED_WORK_DIR).exists(), "the work folder is removed")
    }

    @Test
    fun Export_ExeWithoutJpackageFallsBackToTheSingleJar() {
        val result = exporter(TestLaunchers.unavailable).export(project(), ExportOptions(embedPack = true))

        assertTrue(result.success)
        assertEquals(File(builds, "Game.jar"), result.launcher)
        assertTrue(result.warnings.any { it.warning == ExportWarning.LAUNCHER_NO_JPACKAGE })
        assertEquals(listOf("Game.jar"), names(builds))
    }

    @Test
    fun Export_PackOnlyIgnoresTheEmbedOption() {
        assertTrue(exporter().export(project(), ExportOptions(target = ExportTarget.PACK_ONLY, embedPack = true)).success)
        assertTrue(File(builds, AssetsPacker.BIN_FILE).isFile)
    }

    @Test
    fun JPackageCommand_EmbeddedPackPointsTheGameAtTheExeFolder() {
        val cmd = JPackageLauncher.command(File("jpackage.exe"), "Game", "1.0.0", File("in"), File("out"), null, BuildMode.RELEASE, embeddedPack = true)
        assertTrue("-D${JPackageLauncher.HOME_PROPERTY}=\$APPDIR\\.." in cmd)
        assertTrue(cmd.none { it.startsWith("-D${JPackageLauncher.PACK_PATH_PROPERTY}=") })
    }

    private companion object {
        const val TEX_ID = "0123456789abcdef0123456789abcdef"
    }
}
