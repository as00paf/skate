package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.assets.pack.EmbeddedPack
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.jar.JarFile
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ExportPlatformsTest {
    @TempDir
    lateinit var dir: File

    private val requested = mutableListOf<String>()
    private val exeCalls = mutableListOf<LauncherRequest>()

    private fun jar(name: String) = File(dir, "libs/$name").apply {
        parentFile.mkdirs()
        ZipOutputStream(outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
            zip.write("Manifest-Version: 1.0\r\nMain-Class: Game\r\n\r\n".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("platform.txt")); zip.write(name.toByteArray()); zip.closeEntry()
        }
    }

    private fun project(): Project {
        val scene = File(dir, "Scenes/Main.scene").apply { parentFile.mkdirs(); writeText("{}") }
        val file = File(dir, "Game.skateproject").also { it.writeText("{}") }
        return Project(name = "Skate: Park", projectPath = file.absolutePath, defaultScene = scene.absolutePath, scenesPath = listOf(scene.absolutePath))
    }

    private fun exporter() = ProjectExporter(mockk<LoggerService>(relaxed = true), File(dir, "no-strings"), launcherBuilder = TestLaunchers.fakeExe(exeCalls)) { name ->
        requested += name
        GameJarSearch(jar(name), emptyList())
    }

    @Test
    fun AndroidExport_WritesOnlyThePack_InBuildsAndroid() {
        val result = exporter().export(project(), ExportOptions(target = ExportTarget.ANDROID, embedPack = true))
        assertTrue(result.success, result.toString())
        assertTrue(requested.isEmpty(), "no game jar")
        assertNull(result.launcher)
        assertTrue(File(dir, "Builds/android/${AssetsPacker.BIN_FILE}").isFile)
    }

    @Test
    fun LinuxExport_ShipsTheLinuxJarAndAShellLauncher_InBuildsLinux() {
        val result = exporter().export(project(), ExportOptions(target = ExportTarget.LINUX))
        assertTrue(result.success, result.toString())
        assertEquals(listOf(GameJarLocator.LINUX_NAME), requested)
        val out = File(dir, "Builds/linux")
        assertEquals(File(out, ProjectExporter.UNIX_LAUNCHER), result.launcher)
        assertEquals(
            "#!/bin/sh\ncd \"$(dirname \"$0\")\" || exit 1\nexec java -jar \"skate-game.jar\"\n",
            result.launcher.orFail().readText(),
        )
        JarFile(File(out, ProjectExporter.GAME_JAR)).use { assertEquals(GameJarLocator.LINUX_NAME, it.getInputStream(it.getEntry("platform.txt")).readBytes().decodeToString()) }
        assertTrue(File(out, AssetsPacker.BIN_FILE).isFile)
        assertTrue(exeCalls.isEmpty(), "no jpackage exe off Windows")
        assertFalse(File(out, ProjectExporter.LAUNCHER).exists())
    }

    @Test
    fun MacosExport_WithThePackInTheJar_StartsOnTheMainThread() {
        val result = exporter().export(project(), ExportOptions(target = ExportTarget.MACOS, embedPack = true))
        assertTrue(result.success, result.toString())
        assertEquals(listOf(GameJarLocator.MACOS_NAME), requested)
        val out = File(dir, "Builds/macos")
        assertEquals("#!/bin/sh\ncd \"$(dirname \"$0\")\" || exit 1\nexec java -XstartOnFirstThread -jar \"Skate Park.jar\"\n", File(out, ProjectExporter.UNIX_LAUNCHER).readText())
        JarFile(File(out, "Skate Park.jar")).use { assertTrue(it.getEntry(EmbeddedPack.INDEX) != null, "the pack is inside the jar") }
        assertFalse(File(out, AssetsPacker.BIN_FILE).exists())
        assertFalse(File(out, ProjectExporter.GAME_JAR).exists())
    }

    @Test
    fun WindowsExport_StillAsksForTheWindowsJar_AndRemovesAShellLauncher() {
        val out = File(dir, "Builds").also { it.mkdirs() }
        File(out, ProjectExporter.UNIX_LAUNCHER).writeText("old")
        assertTrue(exporter().export(project(), ExportOptions(launcher = GameLauncher.JAR)).success)
        assertEquals(listOf(GameJarLocator.PREFERRED_NAME), requested)
        assertFalse(File(out, ProjectExporter.UNIX_LAUNCHER).exists())
    }

    @Test
    fun UnixLauncher_DebugPassesTheFlagAndWaitsAfterACrash() {
        val debug = ProjectExporter.unixLauncher("skate-game.jar", BuildMode.DEBUG, macos = false, embedded = false)
        assertTrue("java -Dskate.debug=true -jar \"skate-game.jar\"\nstatus=$?\n" in debug, debug)
        assertTrue("read -r _" in debug && debug.endsWith("exit \"\$status\"\n"), debug)
        val embedded = ProjectExporter.unixLauncher("Game.jar", BuildMode.DEBUG, macos = true, embedded = true)
        assertTrue("java -XstartOnFirstThread -jar \"Game.jar\"\n" in embedded, "the pack index turns debug on: $embedded")
    }

    @Test
    fun Locator_FindsEachPlatformsJar_AndWindowsIgnoresThem() {
        val libs = File(dir, "build/libs")
        val linux = jar(GameJarLocator.LINUX_NAME).copyTo(File(libs, GameJarLocator.LINUX_NAME))
        val macos = jar(GameJarLocator.MACOS_NAME).copyTo(File(libs, GameJarLocator.MACOS_NAME))
        assertNull(GameJarLocator.jarIn(libs), "a platform jar is never the Windows jar")
        assertEquals(linux, GameJarLocator.jarIn(libs, GameJarLocator.LINUX_NAME))
        val configured = File(libs, "custom.jar").apply { writeText("x") }
        assertEquals(macos, GameJarLocator.jarIn(configured, GameJarLocator.MACOS_NAME), "next to a configured jar file")
        val locator = GameJarLocator(editorCodeSource = File(dir, "build/classes/kotlin/main"), systemProperty = { null }, editorBuildTime = { null })
        assertEquals(linux.absoluteFile, locator.locate(GameJarLocator.LINUX_NAME).jar?.absoluteFile)
    }

    @Test
    fun Targets_NameTheirJars() {
        assertEquals(listOf(ExportTarget.WINDOWS, ExportTarget.LINUX, ExportTarget.MACOS, ExportTarget.ANDROID, ExportTarget.PACK_ONLY), ExportTarget.entries)
        assertNull(ExportTarget.PACK_ONLY.gameJar)
        assertNull(ExportTarget.ANDROID.gameJar, "the editor builds the APK from the pack")
        assertEquals(ProjectExporter.GAME_JAR, ExportTarget.WINDOWS.gameJar)
    }
}
