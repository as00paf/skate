package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.time.Duration
import java.util.Collections
import java.util.concurrent.TimeUnit

/**
 * With [embeddedPack] the exe points the game at its own folder for settings instead of a loose `game.bin`.
 * [outputDir] holds no earlier launcher; the caller deletes [workDir]. [onWait] gets a file another program holds,
 * before each pause.
 */
data class LauncherRequest(
    val name: String,
    val version: String,
    val jar: File,
    val icon: File?,
    val mode: BuildMode,
    val outputDir: File,
    val workDir: File,
    val embeddedPack: Boolean = false,
    val cancellation: ExportCancellation = ExportCancellation(),
    val onWait: (File) -> Unit = {},
)

sealed interface LauncherResult {
    /** [iconApplied] is false when the icon could not be read. */
    data class Built(val exe: File, val iconApplied: Boolean) : LauncherResult

    data class Unavailable(val searched: List<File>) : LauncherResult

    data class Failed(val log: String) : LauncherResult
}

/** Behind an interface so tests never start `jpackage`. */
fun interface LauncherBuilder {
    fun build(request: LauncherRequest, onProgress: (Float) -> Unit): LauncherResult
}

data class CommandResult(val exitCode: Int, val log: List<String>) {
    val isSuccess: Boolean get() = exitCode == 0
}

/** Behind an interface so tests never start a process (the engine cannot use the editor's runner). */
fun interface CommandRunner {
    fun run(command: List<String>, workingDir: File, timeout: Duration, cancellation: ExportCancellation): CommandResult

    companion object {
        /** On timeout or cancel the process tree is killed. */
        val SYSTEM = CommandRunner { command, workingDir, timeout, cancellation ->
            val process = ProcessBuilder(command).directory(workingDir).redirectErrorStream(true).start()
            process.outputStream.close()
            val log = Collections.synchronizedList(mutableListOf<String>())
            val reader = Thread({ process.inputStream.bufferedReader().useLines { lines -> lines.forEach { log += it } } }, "jpackage-output")
                .apply { isDaemon = true; start() }
            val finished = cancellation.stopping({ killTree(process) }) {
                process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)
            }
            if (!finished) {
                killTree(process)
                process.waitFor(5, TimeUnit.SECONDS)
            }
            reader.join(2_000)
            CommandResult(if (finished) process.exitValue() else -1, synchronized(log) { log.toList() })
        }

        private fun killTree(process: Process) {
            process.descendants().forEach { it.destroyForcibly() }
            process.destroyForcibly()
        }
    }
}

data class JdkTools(val jpackage: File, val home: File)

/** A JRE or jlinked runtime has no `jpackage`, so the editor may need `JAVA_HOME` to point at a JDK 17+. */
class JdkToolsLocator(
    private val javaHome: String? = System.getProperty("java.home"),
    private val env: (String) -> String? = System::getenv,
    private val windows: Boolean = System.getProperty("os.name").orEmpty().startsWith("Windows"),
) {
    fun candidates(): List<File> {
        val exe = if (windows) "jpackage.exe" else "jpackage"
        val homes = listOfNotNull(javaHome, env("JAVA_HOME")).filter { it.isNotBlank() }.map { File(File(it), "bin") }
        val path = env("PATH").orEmpty().split(File.pathSeparatorChar).filter { it.isNotBlank() }.map(::File)
        return (homes + path).map { File(it, exe).absoluteFile }.distinct()
    }

    fun locate(): JdkTools? = candidates().firstOrNull { it.isFile }?.let { JdkTools(it, it.parentFile.parentFile) }
}

/**
 * ```
 * <name>.exe        the launcher (Debug: console build)
 * app/              skate-game.jar and the launcher config
 * runtime/          the bundled Java runtime (jlinked from the editor's JDK)
 * game.bin, ...     the pack and settings, written by the export next to the exe
 * ```
 * The game finds `game.bin` through [PACK_PATH_PROPERTY], so it starts from any working directory.
 *
 * jlink copies the runtime's DLLs from the JDK's unsigned `jmods`, which Windows Smart App Control refuses to load;
 * [installSignedNatives] swaps in the signed copies from the JDK's `bin/`.
 */
class JPackageLauncher(
    private val logger: LoggerService,
    private val locate: () -> JdkTools? = { JdkToolsLocator().locate() },
    private val runner: CommandRunner = CommandRunner.SYSTEM,
    pause: (Long) -> Unit = Thread::sleep,
    private val searched: () -> List<File> = { JdkToolsLocator().candidates() },
) : LauncherBuilder {
    private val retry = FileRetry(pause)

    override fun build(request: LauncherRequest, onProgress: (Float) -> Unit): LauncherResult {
        val tools = locate() ?: return LauncherResult.Unavailable(searched())
        val work = request.workDir
        val input = File(work, "input").apply { mkdirs() }
        request.jar.copyTo(File(input, ProjectExporter.GAME_JAR), overwrite = true)
        val ico = request.icon?.let { IcoWriter.fromFile(it) }?.let { bytes -> File(work, "icon.ico").apply { writeBytes(bytes) } }
        if (request.icon != null && ico == null) logger.logEngine("Export: icon ${request.icon} is not a readable image; the exe keeps the default icon", LogLevel.WARN)
        val name = exeName(request.name)
        val dest = File(work, "out")
        onProgress(0.1f)
        val appVersion = version(request.version)
        val jpackage = command(tools.jpackage, name, appVersion, input, dest, ico, request.mode, request.embeddedPack)
        val result = runner.run(jpackage, work, TIMEOUT, request.cancellation)
        request.cancellation.check()
        if (!result.isSuccess) {
            val log = result.log.takeLast(LOG_LINES).joinToString("\n").ifBlank { "jpackage exit code ${result.exitCode}" }
            logger.logEngine("Export: jpackage failed (${result.exitCode}):\n$log", LogLevel.ERROR)
            return LauncherResult.Failed(log)
        }
        onProgress(0.8f)
        val image = File(dest, name)
        installSignedNatives(File(image, RUNTIME_DIR), tools.home, retry, request.onWait)
        image.listFiles().orEmpty().forEach { file ->
            holding(file) {
                retry.run({ request.onWait(file) }) {
                    Files.move(file.toPath(), File(request.outputDir, file.name).toPath())
                }
            }
        }
        onProgress(1f)
        return LauncherResult.Built(File(request.outputDir, "$name.exe"), iconApplied = ico != null)
    }

    companion object {
        const val APP_DIR = "app"
        const val RUNTIME_DIR = "runtime"
        const val APP_MARKER = ".jpackage.xml"
        /** Mirrors `GameBin.PATH_PROPERTY`; the engine cannot import the game package. */
        const val PACK_PATH_PROPERTY = "skate.bin"
        /** Mirrors `GameBin.HOME_PROPERTY`. */
        const val HOME_PROPERTY = "skate.home"
        const val FALLBACK_NAME = "Game"
        const val FALLBACK_VERSION = "1.0.0"
        private const val LOG_LINES = 40
        private val TIMEOUT: Duration = Duration.ofMinutes(10)
        private val JLINK_OPTIONS = listOf("--strip-debug", "--no-header-files", "--no-man-pages", "--strip-native-commands")
        private val RESERVED = Regex("^(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])$", RegexOption.IGNORE_CASE)

        fun command(jpackage: File, name: String, version: String, input: File, dest: File, icon: File?, mode: BuildMode, embeddedPack: Boolean = false): List<String> = buildList {
            add(jpackage.path)
            addAll(listOf("--type", "app-image", "--name", name, "--app-version", version))
            addAll(listOf("--input", input.path, "--main-jar", ProjectExporter.GAME_JAR, "--dest", dest.path))
            if (embeddedPack) addAll(listOf("--java-options", "-D$HOME_PROPERTY=\$APPDIR\\.."))
            else addAll(listOf("--java-options", "-D$PACK_PATH_PROPERTY=\$APPDIR\\..\\${AssetsPacker.BIN_FILE}"))
            if (mode == BuildMode.DEBUG) {
                addAll(listOf("--java-options", "-D${ProjectExporter.DEBUG_PROPERTY}=true", "--win-console"))
            }
            icon?.let { addAll(listOf("--icon", it.path)) }
            addAll(listOf("--jlink-options", JLINK_OPTIONS.joinToString(" ")))
        }

        /** Drops characters Windows or jpackage refuses; an empty or reserved result becomes [FALLBACK_NAME]. */
        fun exeName(projectName: String): String {
            val cleaned = projectName.filter { it.isLetterOrDigit() || it in " -_.()" }.trim().trimEnd('.').trim()
            return if (cleaned.isEmpty() || RESERVED.matches(cleaned)) FALLBACK_NAME else cleaned
        }

        /** Windows jpackage takes up to three numbers (minor 0..255, build 0..65535): `2.1.0-beta` gives `2.1.0`. */
        fun version(version: String): String {
            val parts = Regex("^\\s*v?(\\d+(?:\\.\\d+){0,2})").find(version)?.groupValues?.get(1)?.split('.')
                ?: return FALLBACK_VERSION
            val limits = listOf(255L, 255L, 65535L)
            return parts.mapIndexed { i, p -> p.toBigInteger().min(limits[i].toBigInteger()).toString() }.joinToString(".")
        }

        private fun holding(file: File, action: () -> Unit) {
            try {
                action()
            } catch (e: IOException) {
                throw ExportFileHeldException(file, e)
            }
        }

        private fun installSignedNatives(runtime: File, jdkHome: File, retry: FileRetry, onWait: (File) -> Unit) {
            val bin = File(runtime, "bin")
            val jdkBin = File(jdkHome, "bin")
            for (file in bin.walkTopDown().filter { it.isFile }) {
                val signed = File(jdkBin, file.relativeTo(bin).path)
                if (signed.isFile && signed.canonicalFile != file.canonicalFile) {
                    holding(file) { retry.run({ onWait(file) }) { signed.copyTo(file, overwrite = true) } }
                }
            }
        }
    }
}
