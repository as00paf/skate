package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.launcher.GameBin
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.io.File
import java.time.Duration
import javax.imageio.ImageIO

class JPackageLauncherTest {
    @TempDir
    lateinit var dir: File

    private val out by lazy { File(dir, "builds").apply { mkdirs() } }
    private val jdk by lazy { File(dir, "jdk").apply { File(this, "bin/server").mkdirs() } }
    private val jpackage by lazy { File(jdk, "bin/jpackage.exe").apply { writeText("") } }
    private val jar by lazy { File(dir, "skate-game.jar").apply { writeText("jar") } }

    /** Plays jpackage: records the command and the input it saw, then writes an app-image (or fails with [exit]). */
    private inner class FakeJPackage(val exit: Int = 0) : CommandRunner {
        var command: List<String> = emptyList()
        var iconExisted = false
        var inputJar: String? = null

        override fun run(command: List<String>, workingDir: File, timeout: Duration): CommandResult {
            this.command = command
            fun arg(name: String) = command.getOrNull(command.indexOf(name) + 1)
            iconExisted = arg("--icon")?.let { File(it).isFile } ?: false
            inputJar = File(arg("--input")!!, arg("--main-jar")!!).takeIf { it.isFile }?.readText()
            if (exit != 0) return CommandResult(exit, listOf("Error: Invalid Option: [--bad]"))
            val image = File(arg("--dest")!!, arg("--name")!!)
            File(image, "app").mkdirs()
            File(image, "app/.jpackage.xml").writeText("<state/>")
            File(image, "app/skate-game.jar").writeText(inputJar.orEmpty())
            File(image, "runtime/bin/server").mkdirs()
            File(image, "runtime/bin/nio.dll").writeText("unsigned")
            File(image, "runtime/bin/server/jvm.dll").writeText("unsigned")
            File(image, "runtime/bin/only-in-runtime.dll").writeText("unsigned")
            File(image, "${arg("--name")}.exe").writeText("exe")
            return CommandResult(0, listOf("done"))
        }
    }

    private fun launcher(runner: CommandRunner, tools: JdkTools? = JdkTools(jpackage, jdk)) =
        JPackageLauncher(mockk<LoggerService>(relaxed = true), { tools }, runner) { listOf(File(dir, "searched/jpackage.exe")) }

    private fun request(mode: BuildMode = BuildMode.RELEASE, icon: File? = null, name: String = "My Game") =
        LauncherRequest(name, "1.2.3", jar, icon, mode, out)

    private fun png() = File(dir, "icon.png").also { ImageIO.write(BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB), "png", it) }

    @Test
    fun Build_MovesTheAppImageNextToThePackAndCleansUp() {
        File(jdk, "bin/nio.dll").writeText("signed")
        File(jdk, "bin/server/jvm.dll").writeText("signed")
        val runner = FakeJPackage()
        val progress = mutableListOf<Float>()

        val result = launcher(runner).build(request(icon = png())) { progress += it }

        assertEquals(LauncherResult.Built(File(out, "My Game.exe"), iconApplied = true), result)
        assertTrue(File(out, "My Game.exe").isFile)
        assertEquals("jar", File(out, "app/skate-game.jar").readText(), "the game jar is the jpackage input")
        assertEquals("jar", runner.inputJar)
        assertTrue(runner.iconExisted, "the .ico exists while jpackage runs")
        assertFalse(File(out, JPackageLauncher.WORK_DIR).exists(), "work folder removed")
        assertEquals(progress.sorted(), progress)
        assertEquals(1f, progress.last())
    }

    @Test
    fun Build_ReplacesJlinkedNativesWithTheJdksSignedCopies() {
        File(jdk, "bin/nio.dll").writeText("signed")
        File(jdk, "bin/server/jvm.dll").writeText("signed")
        launcher(FakeJPackage()).build(request()) {}
        assertEquals("signed", File(out, "runtime/bin/nio.dll").readText())
        assertEquals("signed", File(out, "runtime/bin/server/jvm.dll").readText())
        assertEquals("unsigned", File(out, "runtime/bin/only-in-runtime.dll").readText(), "files the JDK lacks are kept")
    }

    @Test
    fun Build_WithoutJPackageIsUnavailableAndRunsNothing() {
        val runner = FakeJPackage()
        val result = launcher(runner, tools = null).build(request()) {}
        assertEquals(LauncherResult.Unavailable(listOf(File(dir, "searched/jpackage.exe"))), result)
        assertTrue(runner.command.isEmpty())
    }

    @Test
    fun Build_JPackageFailureReturnsItsOutputAndKeepsTheOldLauncher() {
        launcher(FakeJPackage()).build(request()) {}
        val result = launcher(FakeJPackage(exit = 1)).build(request()) {}
        assertTrue(result is LauncherResult.Failed && "Invalid Option" in result.log, result.toString())
        assertTrue(File(out, "My Game.exe").isFile, "a failed rebuild does not delete the previous exe")
        assertFalse(File(out, JPackageLauncher.WORK_DIR).exists())
    }

    @Test
    fun Build_UnreadableIconStillBuildsWithoutIcon() {
        val runner = FakeJPackage()
        val result = launcher(runner).build(request(icon = File(dir, "icon.png").apply { writeText("nope") })) {}
        assertEquals(LauncherResult.Built(File(out, "My Game.exe"), iconApplied = false), result)
        assertFalse("--icon" in runner.command)
    }

    @Test
    fun Build_ReplacesAnEarlierExeOfAnotherName() {
        launcher(FakeJPackage()).build(request(name = "Old Name")) {}
        launcher(FakeJPackage()).build(request(name = "New Name")) {}
        assertFalse(File(out, "Old Name.exe").exists())
        assertTrue(File(out, "New Name.exe").isFile)
    }

    @Test
    fun Command_ReleaseIsAWindowedAppImageWithIconAndPackPath() {
        val cmd = JPackageLauncher.command(jpackage, "Game", "1.0.0", File("in"), File("out"), File("icon.ico"), BuildMode.RELEASE)
        assertEquals(jpackage.path, cmd.first())
        fun arg(name: String) = cmd[cmd.indexOf(name) + 1]
        assertEquals("app-image", arg("--type"))
        assertEquals("Game", arg("--name"))
        assertEquals("1.0.0", arg("--app-version"))
        assertEquals(ProjectExporter.GAME_JAR, arg("--main-jar"))
        assertEquals("icon.ico", arg("--icon"))
        assertEquals("-Dskate.bin=\$APPDIR\\..\\game.bin", arg("--java-options"))
        assertTrue("--strip-debug" in arg("--jlink-options"))
        assertFalse("--win-console" in cmd)
        assertFalse(cmd.any { "skate.debug" in it })
    }

    @Test
    fun Command_DebugHasAConsoleAndTheDebugProperty() {
        val cmd = JPackageLauncher.command(jpackage, "Game", "1.0.0", File("in"), File("out"), null, BuildMode.DEBUG)
        assertTrue("--win-console" in cmd)
        assertTrue("-Dskate.debug=true" in cmd)
        assertFalse("--icon" in cmd)
    }

    @Test
    fun PackPathOption_ResolvesToThePackNextToTheExe() {
        val pack = File(out, AssetsPacker.BIN_FILE).apply { writeText("bin") }
        val appDir = File(out, JPackageLauncher.APP_DIR).apply { mkdirs() }
        val option = JPackageLauncher.command(jpackage, "Game", "1.0.0", File("in"), File("out"), null, BuildMode.RELEASE)
            .first { it.startsWith("-D${GameBin.PATH_PROPERTY}=") }
        // The launcher expands $APPDIR to the app/ folder.
        val value = option.substringAfter("=").replace("\$APPDIR", appDir.path).replace('\\', File.separatorChar)
        assertEquals(pack.canonicalFile, GameBin.resolve(GameBin.candidates(override = value, codeSource = null))?.canonicalFile)
    }

    @Test
    fun PackPathProperty_IsTheOneTheGameReads() {
        assertEquals(GameBin.PATH_PROPERTY, JPackageLauncher.PACK_PATH_PROPERTY)
    }

    @Test
    fun ExeName_DropsCharactersWindowsRefuses() {
        assertEquals("My Game", JPackageLauncher.exeName("My Game"))
        assertEquals("Skate 2 (beta)", JPackageLauncher.exeName("  Skate: 2 (beta)?  "))
        assertEquals("Ollie", JPackageLauncher.exeName("Ollie..."))
        assertEquals("Été", JPackageLauncher.exeName("Été"))
        assertEquals(JPackageLauncher.FALLBACK_NAME, JPackageLauncher.exeName("<>:\"/\\|?*"))
        assertEquals(JPackageLauncher.FALLBACK_NAME, JPackageLauncher.exeName("con"))
    }

    @Test
    fun Version_KeepsTheNumbersJPackageAccepts() {
        assertEquals("1.0.0", JPackageLauncher.version("1.0.0"))
        assertEquals("2.1.0", JPackageLauncher.version("2.1.0-beta"))
        assertEquals("3.4", JPackageLauncher.version("v3.4"))
        assertEquals("1.2.3", JPackageLauncher.version("1.2.3.4"))
        assertEquals("255.255.65535", JPackageLauncher.version("999.300.70000"))
        assertEquals(JPackageLauncher.FALLBACK_VERSION, JPackageLauncher.version("beta"))
        assertEquals(JPackageLauncher.FALLBACK_VERSION, JPackageLauncher.version(""))
    }

    @Test
    fun RemoveLauncher_DeletesOnlyWhatAnExportWrote() {
        File(out, "app").mkdirs()
        File(out, "app/notes.txt").writeText("mine")
        File(out, "tool.exe").writeText("mine")
        File(out, "run-game.bat").writeText("bat")
        File(out, "skate-game.jar").writeText("jar")
        File(out, "game.bin").writeText("bin")
        JPackageLauncher.removeLauncher(out)
        assertFalse(File(out, "run-game.bat").exists())
        assertFalse(File(out, "skate-game.jar").exists())
        assertTrue(File(out, "app/notes.txt").isFile, "an app/ folder without jpackage's marker is not ours")
        assertTrue(File(out, "tool.exe").isFile)
        assertTrue(File(out, "game.bin").isFile)

        File(out, "app/.jpackage.xml").writeText("<state/>")
        File(out, "runtime/legal").mkdirs()
        // jlink and jpackage write read-only files; Windows refuses to delete them as they are.
        File(out, "runtime/legal/LICENSE").apply { writeText("l") }.setReadOnly()
        File(out, "Game.exe").apply { writeText("exe") }.setReadOnly()
        JPackageLauncher.removeLauncher(out)
        assertFalse(File(out, "Game.exe").exists())
        assertFalse(File(out, "app").exists())
        assertFalse(File(out, "runtime").exists())
        assertFalse(File(out, "tool.exe").exists())
        assertTrue(File(out, "game.bin").isFile, "the pack stays")
    }

    @Test
    fun Locator_LooksInJavaHomeThenJavaHomeEnvThenPath() {
        val running = File(dir, "running")
        val env = File(dir, "env")
        val onPath = File(dir, "onpath").apply { mkdirs() }
        val path = listOf(File(dir, "empty").path, onPath.path).joinToString(File.pathSeparator)
        val locator = JdkToolsLocator(running.path, { mapOf("JAVA_HOME" to env.path, "PATH" to path)[it] }, windows = true)
        assertEquals(
            listOf(File(running, "bin/jpackage.exe"), File(env, "bin/jpackage.exe"), File(dir, "empty/jpackage.exe"), File(onPath, "jpackage.exe")).map { it.absoluteFile },
            locator.candidates(),
        )
        assertNull(locator.locate())

        File(onPath, "jpackage.exe").writeText("")
        assertEquals(File(onPath, "jpackage.exe").absoluteFile, locator.locate()?.jpackage)
        File(env, "bin").mkdirs()
        File(env, "bin/jpackage.exe").writeText("")
        assertEquals(JdkTools(File(env, "bin/jpackage.exe").absoluteFile, env.absoluteFile), locator.locate())
    }
}
