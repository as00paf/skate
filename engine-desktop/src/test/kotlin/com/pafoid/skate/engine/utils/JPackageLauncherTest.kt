package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.launcher.GameBin
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.io.File
import java.io.RandomAccessFile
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

        override fun run(
            command: List<String>,
            workingDir: File,
            timeout: Duration,
            cancellation: ExportCancellation,
        ): CommandResult {
            this.command = command
            fun arg(name: String) = command.getOrNull(command.indexOf(name) + 1)
            iconExisted = arg("--icon")?.let { File(it).isFile } ?: false
            inputJar = File(arg("--input").orFail(), arg("--main-jar").orFail()).takeIf { it.isFile }?.readText()
            if (exit != 0) return CommandResult(exit, listOf("Error: Invalid Option: [--bad]"))
            val image = File(arg("--dest").orFail(), arg("--name").orFail())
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

    private fun launcher(
        runner: CommandRunner,
        tools: JdkTools? = JdkTools(jpackage, jdk),
        pause: (Long) -> Unit = {},
    ) = JPackageLauncher(mockk<LoggerService>(relaxed = true), { tools }, runner, pause) {
        listOf(File(dir, "searched/jpackage.exe"))
    }

    private fun request(mode: BuildMode = BuildMode.RELEASE, icon: File? = null, name: String = "My Game") =
        LauncherRequest(name, "1.2.3", jar, icon, mode, out, File(dir, "work").apply { mkdirs() })

    private fun png() = File(dir, "icon.png").also { ImageIO.write(BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB), "png", it) }

    @Test
    fun Build_MovesTheAppImageNextToThePack() {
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
    @EnabledOnOs(OS.WINDOWS)
    fun Build_RuntimeHeldByAnotherProgram_WaitsThenNamesIt() {
        val jpackageRun = FakeJPackage()
        var held: RandomAccessFile? = null
        val scanned = CommandRunner { command, workingDir, timeout, cancellation ->
            jpackageRun.run(command, workingDir, timeout, cancellation).also {
                held = RandomAccessFile(File(dir, "work/out/My Game/runtime/bin/nio.dll"), "r")
            }
        }

        var pauses = 0
        val built = launcher(scanned, pause = { if (++pauses == 3) held?.close() }).build(request()) {}
        assertTrue(built is LauncherResult.Built, built.toString())
        assertTrue(File(out, "runtime/bin/nio.dll").isFile)

        listOf("work", "builds").forEach { File(dir, it).deleteRecursively() }
        out.mkdirs()
        val error = assertThrows(ExportFileHeldException::class.java) { launcher(scanned).build(request()) {} }
        held?.close()
        assertEquals("runtime", error.file.name)
        assertTrue(error.reason.isNotBlank())
    }

    @Test
    fun Build_WithoutJPackageIsUnavailableAndRunsNothing() {
        val runner = FakeJPackage()
        val result = launcher(runner, tools = null).build(request()) {}
        assertEquals(LauncherResult.Unavailable(listOf(File(dir, "searched/jpackage.exe"))), result)
        assertTrue(runner.command.isEmpty())
    }

    @Test
    fun Build_JPackageFailureReturnsItsOutput() {
        val result = launcher(FakeJPackage(exit = 1)).build(request()) {}
        assertTrue(result is LauncherResult.Failed && "Invalid Option" in result.log, result.toString())
    }

    @Test
    fun Build_UnreadableIconStillBuildsWithoutIcon() {
        val runner = FakeJPackage()
        val result = launcher(runner).build(request(icon = File(dir, "icon.png").apply { writeText("nope") })) {}
        assertEquals(LauncherResult.Built(File(out, "My Game.exe"), iconApplied = false), result)
        assertFalse("--icon" in runner.command)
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
