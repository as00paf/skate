package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.project.Project
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FfmpegExportTest {
    @TempDir
    lateinit var dir: File

    private val requested = mutableListOf<String>()

    private fun jar(name: String) = File(dir, "libs/$name").apply {
        parentFile.mkdirs()
        ZipOutputStream(outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
            zip.write("Manifest-Version: 1.0\r\nMain-Class: Game\r\n\r\n".toByteArray())
            zip.closeEntry()
        }
    }

    private fun build(platform: String, root: File = File(dir, "libs/ffmpeg")): File = File(root, platform).apply {
        mkdirs()
        File(this, FfmpegBundle.executable(platform)).writeText("ffmpeg-$platform")
        File(this, FfmpegBundle.LICENSE_FILE).writeText("LGPL")
        File(this, FfmpegBundle.NOTICE_FILE).writeText("notice")
    }

    private fun project(videoExport: Boolean): Project {
        val scene = File(dir, "Scenes/Main.scene").apply { parentFile.mkdirs(); writeText("{}") }
        val file = File(dir, "Game.skateproject").also { it.writeText("{}") }
        return Project(
            name = "Game",
            projectPath = file.absolutePath,
            defaultScene = scene.absolutePath,
            scenesPath = listOf(scene.absolutePath),
            includeVideoExport = videoExport,
        )
    }

    private fun exporter(found: (String) -> File?) = ProjectExporter(
        mockk<LoggerService>(relaxed = true),
        File(dir, "no-strings"),
        launcherBuilder = TestLaunchers.fakeExe(),
        ffmpegSearch = { platform ->
            requested += platform
            FfmpegSearch(found(platform), listOf(File(dir, "searched/$platform")))
        },
    ) { name -> GameJarSearch(jar(name), emptyList()) }

    @Test
    fun Program_IsTheOneBesideTheGamesJar_WhereverTheLauncherKeepsIt() {
        val game = File(dir, "Game").apply { mkdirs() }
        val shipped = File(game, "tools/ffmpeg.exe").apply { parentFile.mkdirs(); writeText("shipped") }
        val single = File(game, "Game.jar").apply { writeText("") }
        val launched = File(game, "app/game.jar").apply { parentFile.mkdirs(); writeText("") }
        assertEquals(shipped, FfmpegBundle.program("win64", single, null))
        assertEquals(shipped, FfmpegBundle.program("win64", launched, null))
        assertNull(FfmpegBundle.program("linux64", single, null))
        val elsewhere = File(build("win64", File(dir, "builds")), "ffmpeg.exe")
        assertEquals(shipped, FfmpegBundle.program("win64", single, elsewhere.parentFile.parent))
        shipped.delete()
        assertEquals(elsewhere, FfmpegBundle.program("win64", single, elsewhere.parentFile.parent))
    }

    @Test
    fun HostPlatform_NamesTheBuildFolder() {
        val hosts = listOf("Windows 11", "Linux", "Mac OS X", "SunOS").map { FfmpegBundle.hostPlatform(it) }
        assertEquals(listOf("win64", "linux64", "macos", null), hosts)
    }

    private fun shipped(out: File, platform: String) = FfmpegBundle.shippedFiles(platform).map { File(out, it) }

    @Test
    fun WindowsExport_WithVideoExportOn_ShipsFfmpegAndItsNotices() {
        val source = build("win64")
        val result = exporter { source }.export(project(videoExport = true))
        assertTrue(result.success, result.toString())
        assertEquals(listOf("win64"), requested)
        val out = File(dir, "Builds")
        assertEquals(listOf("ffmpeg-win64", "LGPL", "notice"), shipped(out, "win64").map { it.readText() })
        assertTrue(result.warnings.none { it.warning == ExportWarning.VIDEO_EXPORT_FFMPEG_MISSING })
    }

    @Test
    fun LinuxExport_WithVideoExportOn_ShipsAnExecutableFfmpeg() {
        val source = build("linux64")
        val result = exporter { source }.export(project(videoExport = true), ExportOptions(target = ExportTarget.LINUX))
        assertTrue(result.success, result.toString())
        assertEquals(listOf("linux64"), requested)
        val exe = File(dir, "Builds/linux/tools/ffmpeg")
        assertEquals("ffmpeg-linux64", exe.readText())
        assertTrue(exe.canExecute())
    }

    @Test
    fun Export_WithVideoExportOff_ShipsNeitherFfmpegNorTheNotices_AndRemovesAnEarlierCopy() {
        val source = build("win64")
        exporter { source }.export(project(videoExport = true))
        val out = File(dir, "Builds")
        assertTrue(shipped(out, "win64").all { it.isFile })
        requested.clear()

        val result = exporter { source }.export(project(videoExport = false))

        assertTrue(result.success, result.toString())
        assertTrue(requested.isEmpty(), "no search when the option is off")
        assertTrue(shipped(out, "win64").none { it.exists() })
        assertFalse(File(out, FfmpegBundle.TOOLS_DIR).exists())
    }

    @Test
    fun Export_WithVideoExportOn_AndNoBuild_WarnsWithTheSearchedFolders_AndShipsNothing() {
        val result = exporter { null }.export(project(videoExport = true), ExportOptions(target = ExportTarget.MACOS))
        assertTrue(result.success, result.toString())
        val warning = result.warnings.single { it.warning == ExportWarning.VIDEO_EXPORT_FFMPEG_MISSING }
        assertEquals(listOf(File(dir, "searched/macos").path), warning.args)
        assertFalse(File(dir, "Builds/macos/tools").exists())
    }

    @Test
    fun PackOnlyExport_NeverShipsFfmpeg() {
        val options = ExportOptions(target = ExportTarget.PACK_ONLY)
        val result = exporter { build(it) }.export(project(videoExport = true), options)
        assertTrue(result.success, result.toString())
        assertTrue(requested.isEmpty())
    }

    @Test
    fun Locate_FindsTheBuildBesideTheGameJars_InADevRun() {
        val repo = File(dir, "repo").apply { mkdirs(); File(this, "settings.gradle.kts").writeText("") }
        val classes = File(repo, "engine-runtime/build/classes/kotlin/main").apply { mkdirs() }
        val expected = build("linux64", File(repo, "build/libs/ffmpeg"))
        val search = FfmpegBundle.locate("linux64", editorCodeSource = classes, systemProperty = null)
        assertEquals(expected.absoluteFile.normalize(), search.folder)
    }

    @Test
    fun Locate_SkipsAnIncompleteBuild_AndFallsBackToTheSystemProperty() {
        val install = File(dir, "install/lib").apply { mkdirs() }
        val editorJar = File(install, "skate.jar").apply { writeText("jar") }
        build("win64", File(install, "ffmpeg")).let { File(it, FfmpegBundle.NOTICE_FILE).delete() }
        val configured = File(dir, "configured")
        val expected = build("win64", configured)

        val search = FfmpegBundle.locate("win64", editorCodeSource = editorJar, systemProperty = configured.path)

        assertEquals(expected.absoluteFile.normalize(), search.folder)
        val searched = listOf(File(install, "ffmpeg/win64"), File(configured, "win64"))
            .map { it.absoluteFile.normalize() }
        assertEquals(searched, search.searched)
    }

    @Test
    fun Locate_WithNoBuild_ReturnsNoFolder() {
        assertNull(FfmpegBundle.locate("macos", editorCodeSource = null, systemProperty = " ").folder)
    }

    @Test
    fun Platform_IsOnlyForDesktopTargets() {
        val platforms = ExportTarget.entries.map { FfmpegBundle.platform(it) }
        assertEquals(listOf("win64", "linux64", "macos", null, null), platforms)
    }
}
