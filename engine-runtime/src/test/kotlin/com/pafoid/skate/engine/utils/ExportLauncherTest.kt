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
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

class ExportLauncherTest {
    @TempDir
    lateinit var dir: File

    private val builds by lazy { File(dir, "Builds") }
    private val jar by lazy { File(dir, "fake-game.jar").apply { writeText("jar") } }

    private fun project(iconPath: String = ""): Project {
        val scene = File(dir, "Scenes/Main.scene").apply { parentFile.mkdirs(); writeText("{}") }
        val file = File(dir, "Game.skateproject").also { it.writeText("{}") }
        return Project(name = "Skate: Park", version = "2.1.0-beta", projectPath = file.absolutePath, defaultScene = scene.absolutePath, scenesPath = listOf(scene.absolutePath), iconPath = iconPath)
    }

    private fun exporter(launcher: LauncherBuilder) =
        ProjectExporter(mockk<LoggerService>(relaxed = true), File(dir, "no-strings"), launcherBuilder = launcher) { GameJarSearch(jar, emptyList()) }

    @Test
    fun Export_BuildsTheExeWithProjectNameVersionJarAndIcon() {
        File(dir, "Textures").mkdirs()
        ImageIO.write(BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), "png", File(dir, "Textures/icon.png"))
        val calls = mutableListOf<LauncherRequest>()

        val result = exporter(TestLaunchers.fakeExe(calls)).export(project(iconPath = "Textures/icon.png"))

        assertTrue(result.success, result.toString())
        val request = calls.single()
        assertEquals("Skate: Park", request.name)
        assertEquals("2.1.0-beta", request.version)
        assertEquals(jar, request.jar)
        assertEquals(File(dir, "Textures/icon.png").canonicalFile, request.icon?.canonicalFile)
        assertEquals(BuildMode.RELEASE, request.mode)
        assertEquals(builds.absoluteFile, request.outputDir.absoluteFile)
        assertEquals(File(builds, "Skate Park.exe"), result.launcher)
        assertFalse(File(builds, ProjectExporter.LAUNCHER).exists(), "no .bat next to the exe")
        assertFalse(File(builds, ProjectExporter.GAME_JAR).exists(), "the jar lives in app/")
        assertFalse(File(builds, ProjectExporter.DEBUG_LAUNCHER).exists(), "release has no debug script")
        assertTrue(File(builds, AssetsPacker.BIN_FILE).isFile, "the pack sits next to the exe")
        assertTrue(result.warnings.none { it.warning == ExportWarning.LAUNCHER_NO_JPACKAGE })
    }

    @Test
    fun Export_EngineIconResolvesToTheEngineFile() {
        val calls = mutableListOf<LauncherRequest>()
        assertTrue(exporter(TestLaunchers.fakeExe(calls)).export(project()).success)
        val icon = calls.single().icon
        assertTrue(icon != null && icon.isFile, "no project icon: the engine icon becomes the exe icon ($icon)")
    }

    @Test
    fun Export_DebugExeGetsAScriptThatKeepsTheConsoleOpen() {
        val result = exporter(TestLaunchers.fakeExe()).export(project(), ExportOptions(mode = BuildMode.DEBUG))
        assertTrue(result.success)
        assertEquals("@ECHO OFF\r\ncd /d \"%~dp0\"\r\n\"Skate Park.exe\"\r\nif errorlevel 1 pause\r\n", File(builds, ProjectExporter.DEBUG_LAUNCHER).readText())
    }

    @Test
    fun Export_WithoutJPackageFallsBackToTheBatWithAWarning() {
        val result = exporter(TestLaunchers.unavailable).export(project())
        assertTrue(result.success)
        assertEquals(File(builds, ProjectExporter.LAUNCHER), result.launcher)
        assertTrue(File(builds, ProjectExporter.GAME_JAR).isFile)
        val warning = result.warnings.single { it.warning == ExportWarning.LAUNCHER_NO_JPACKAGE }
        assertEquals(listOf(File("nowhere/bin").path), warning.args)
    }

    @Test
    fun Export_SwitchingLauncherRemovesTheOtherOne() {
        assertTrue(exporter(TestLaunchers.fakeExe()).export(project()).success)
        assertTrue(exporter(TestLaunchers.unavailable).export(project()).success)
        assertFalse(File(builds, "Skate Park.exe").exists(), "an old exe would start an old jar with the new pack")
        assertFalse(File(builds, JPackageLauncher.APP_DIR).exists())
        assertFalse(File(builds, JPackageLauncher.RUNTIME_DIR).exists())

        assertTrue(exporter(TestLaunchers.fakeExe()).export(project()).success)
        assertFalse(File(builds, ProjectExporter.LAUNCHER).exists())
        assertFalse(File(builds, ProjectExporter.GAME_JAR).exists())
    }

    @Test
    fun Export_JPackageFailureFailsTheExportWithItsOutput() {
        val result = exporter { _, _ -> LauncherResult.Failed("Error: bad icon") }.export(project())
        assertEquals(ExportFailure.LAUNCHER_FAILED, result.failure)
        assertEquals(ExportDetail.LAUNCHER_FAILED, result.detail)
        assertEquals(listOf("Error: bad icon"), result.detailArgs)
        assertNull(result.launcher)
    }

    @Test
    fun Export_UnreadableIconIsAWarning() {
        val result = exporter(TestLaunchers.fakeExe(iconApplied = false)).export(project())
        assertTrue(result.success)
        assertTrue(result.warnings.any { it.warning == ExportWarning.EXE_ICON_UNREADABLE }, result.warnings.toString())
    }

    @Test
    fun Export_BuiltExeWarnsThatItIsUnsigned() {
        val result = exporter(TestLaunchers.fakeExe()).export(project())
        assertTrue(result.success)
        assertEquals(File(builds, "Skate Park.exe"), result.launcher)
        val unsigned = result.warnings.filter { it.warning == ExportWarning.EXE_UNSIGNED }
        assertEquals(listOf(ExportNotice(ExportWarning.EXE_UNSIGNED)), unsigned)
    }

    @Test
    fun Export_NoExeMeansNoUnsignedWarning() {
        val cases = listOf(
            "JAR launcher" to (TestLaunchers.fakeExe() to ExportOptions(launcher = GameLauncher.JAR)),
            "jpackage fallback" to (TestLaunchers.unavailable to ExportOptions()),
            "Android" to (TestLaunchers.fakeExe() to ExportOptions(target = ExportTarget.ANDROID)),
            "Linux" to (TestLaunchers.fakeExe() to ExportOptions(target = ExportTarget.LINUX)),
            "pack only" to (TestLaunchers.fakeExe() to ExportOptions(target = ExportTarget.PACK_ONLY)),
        )
        for ((name, case) in cases) {
            val result = exporter(case.first).export(project(), case.second)
            assertTrue(result.success, "$name: $result")
            assertTrue(result.warnings.none { it.warning == ExportWarning.EXE_UNSIGNED }, "$name: ${result.warnings}")
        }
    }

    @Test
    fun Export_ReportsLauncherProgressInsideItsStep() {
        val seen = mutableListOf<ExportProgress>()
        assertTrue(exporter(TestLaunchers.fakeExe()).export(project()) { seen += it }.success)
        val launcher = seen.filter { it.step == ExportStep.WRITING_LAUNCHER }.map { it.fraction }
        assertEquals(listOf(0f, 0.5f, 1f), launcher)
    }

    @Test
    fun Export_PackOnlyNeverBuildsALauncher() {
        val calls = mutableListOf<LauncherRequest>()
        val result = exporter(TestLaunchers.fakeExe(calls)).export(project(), ExportOptions(target = ExportTarget.PACK_ONLY))
        assertTrue(result.success)
        assertTrue(calls.isEmpty())
        assertNull(result.launcher)
    }
}
