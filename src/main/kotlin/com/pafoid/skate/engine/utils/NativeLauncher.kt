package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Duration
import java.util.concurrent.TimeUnit

/**
 * What [LauncherBuilder.build] needs: the game [jar], the exe [name] and [version], an optional [icon] image.
 * [embeddedPack]: the jar carries the pack (AST-43), so the exe points the game at its own folder for settings
 * instead of at a loose `game.bin`.
 */
data class LauncherRequest(
    val name: String,
    val version: String,
    val jar: File,
    val icon: File?,
    val mode: BuildMode,
    val outputDir: File,
    val embeddedPack: Boolean = false,
)

sealed interface LauncherResult {
    /** [exe] was written to the output folder with its `app/` and `runtime/` folders. [iconApplied] is false when the icon could not be read. */
    data class Built(val exe: File, val iconApplied: Boolean) : LauncherResult

    /** No `jpackage` was found ([searched] lists where it was looked for). */
    data class Unavailable(val searched: List<File>) : LauncherResult

    /** `jpackage` ran and failed; [log] is the end of its output. */
    data class Failed(val log: String) : LauncherResult
}

/** Builds the exported game's native launcher (AST-31). Behind an interface so tests never start `jpackage`. */
fun interface LauncherBuilder {
    /** Blocking; [onProgress] gets the completed part (0..1). */
    fun build(request: LauncherRequest, onProgress: (Float) -> Unit): LauncherResult
}

/** How a command ended: its exit code (-1 when it timed out) and its merged output. */
data class CommandResult(val exitCode: Int, val log: List<String>) {
    val isSuccess: Boolean get() = exitCode == 0
}

/** Runs `jpackage`. Behind an interface so tests never start a process (the engine cannot use the editor's runner). */
fun interface CommandRunner {
    fun run(command: List<String>, workingDir: File, timeout: Duration): CommandResult

    companion object {
        /** [ProcessBuilder] with stdout and stderr merged; on timeout the process tree is killed. */
        val SYSTEM = CommandRunner { command, workingDir, timeout ->
            val process = ProcessBuilder(command).directory(workingDir).redirectErrorStream(true).start()
            process.outputStream.close()
            val log = java.util.Collections.synchronizedList(mutableListOf<String>())
            val reader = Thread({ process.inputStream.bufferedReader().useLines { lines -> lines.forEach { log += it } } }, "jpackage-output")
                .apply { isDaemon = true; start() }
            val finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)
            if (!finished) {
                process.descendants().forEach { it.destroyForcibly() }
                process.destroyForcibly().waitFor(5, TimeUnit.SECONDS)
            }
            reader.join(2_000)
            CommandResult(if (finished) process.exitValue() else -1, synchronized(log) { log.toList() })
        }
    }
}

/** A JDK's `jpackage` and the JDK it belongs to ([home], whose `bin/` holds the signed native files). */
data class JdkTools(val jpackage: File, val home: File)

/**
 * Finds `jpackage`: in the running JDK (`java.home`), then `JAVA_HOME`, then each `PATH` folder. A JRE (or a
 * jlinked runtime) has no `jpackage`, so the editor may need `JAVA_HOME` to point at a JDK 17+.
 */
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
 * The jpackage launcher (AST-31): `<name>.exe` with the project icon and a bundled Java runtime, so players need no
 * Java install. Output folder layout:
 * ```
 * <name>.exe        the launcher (Debug: console build)
 * app/              skate-game.jar and the launcher config
 * runtime/          the bundled Java runtime (jlinked from the editor's JDK)
 * game.bin, ...     the pack and settings, written by the export next to the exe
 * ```
 * The game finds `game.bin` through `-Dskate.bin=$APPDIR\..\game.bin` ([PACK_PATH_PROPERTY]), so it starts from
 * any working directory (Steam, a shortcut, a console).
 *
 * jlink copies the runtime's DLLs from the JDK's `jmods`, which are not code-signed; Windows Smart App Control then
 * refuses to load them. The JDK's own `bin/` holds the signed copies of the same build, so they replace the jlinked
 * ones ([installSignedNatives]).
 */
class JPackageLauncher(
    private val logger: LoggerService,
    private val locate: () -> JdkTools? = { JdkToolsLocator().locate() },
    private val runner: CommandRunner = CommandRunner.SYSTEM,
    private val searched: () -> List<File> = { JdkToolsLocator().candidates() },
) : LauncherBuilder {

    override fun build(request: LauncherRequest, onProgress: (Float) -> Unit): LauncherResult {
        val tools = locate() ?: return LauncherResult.Unavailable(searched())
        val work = File(request.outputDir, WORK_DIR)
        try {
            forceDelete(work)
            val input = File(work, "input").apply { mkdirs() }
            request.jar.copyTo(File(input, ProjectExporter.GAME_JAR), overwrite = true)
            val ico = request.icon?.let { IcoWriter.fromFile(it) }?.let { bytes -> File(work, "icon.ico").apply { writeBytes(bytes) } }
            if (request.icon != null && ico == null) logger.logEngine("Export: icon ${request.icon} is not a readable image; the exe keeps the default icon", LogLevel.WARN)
            val name = exeName(request.name)
            val dest = File(work, "out")
            onProgress(0.1f)
            val result = runner.run(command(tools.jpackage, name, version(request.version), input, dest, ico, request.mode, request.embeddedPack), work, TIMEOUT)
            if (!result.isSuccess) {
                val log = result.log.takeLast(LOG_LINES).joinToString("\n").ifBlank { "jpackage exit code ${result.exitCode}" }
                logger.logEngine("Export: jpackage failed (${result.exitCode}):\n$log", LogLevel.ERROR)
                return LauncherResult.Failed(log)
            }
            onProgress(0.8f)
            val image = File(dest, name)
            installSignedNatives(File(image, RUNTIME_DIR), tools.home)
            removeLauncher(request.outputDir)
            image.listFiles().orEmpty().forEach { Files.move(it.toPath(), File(request.outputDir, it.name).toPath(), StandardCopyOption.REPLACE_EXISTING) }
            onProgress(1f)
            return LauncherResult.Built(File(request.outputDir, "$name.exe"), iconApplied = ico != null)
        } finally {
            forceDelete(work)
        }
    }

    companion object {
        const val APP_DIR = "app"
        const val RUNTIME_DIR = "runtime"
        /** Marker jpackage writes into `app/`: an `app/` folder without it was not made by an export and is never deleted. */
        const val APP_MARKER = ".jpackage.xml"
        const val WORK_DIR = ".skate-launcher"
        /** The game's pack location property (`GameBin.PATH_PROPERTY`; the engine cannot import the game package). */
        const val PACK_PATH_PROPERTY = "skate.bin"
        /** The game's settings folder property (`GameBin.HOME_PROPERTY`), for a pack inside the jar (AST-43). */
        const val HOME_PROPERTY = "skate.home"
        const val FALLBACK_NAME = "Game"
        const val FALLBACK_VERSION = "1.0.0"
        private const val LOG_LINES = 40
        private val TIMEOUT: Duration = Duration.ofMinutes(10)
        private val JLINK_OPTIONS = listOf("--strip-debug", "--no-header-files", "--no-man-pages", "--strip-native-commands")
        private val RESERVED = Regex("^(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])$", RegexOption.IGNORE_CASE)

        /** The `jpackage` command line for an app-image named [name] in [dest]. */
        fun command(jpackage: File, name: String, version: String, input: File, dest: File, icon: File?, mode: BuildMode, embeddedPack: Boolean = false): List<String> = buildList {
            add(jpackage.path)
            addAll(listOf("--type", "app-image", "--name", name, "--app-version", version))
            addAll(listOf("--input", input.path, "--main-jar", ProjectExporter.GAME_JAR, "--dest", dest.path))
            // $APPDIR is expanded by the launcher to the app/ folder; the pack (or, when it is in the jar, the player's
            // settings) sits one level up, next to the exe.
            if (embeddedPack) addAll(listOf("--java-options", "-D$HOME_PROPERTY=\$APPDIR\\.."))
            else addAll(listOf("--java-options", "-D$PACK_PATH_PROPERTY=\$APPDIR\\..\\${AssetsPacker.BIN_FILE}"))
            if (mode == BuildMode.DEBUG) {
                addAll(listOf("--java-options", "-D${ProjectExporter.DEBUG_PROPERTY}=true", "--win-console"))
            }
            icon?.let { addAll(listOf("--icon", it.path)) }
            addAll(listOf("--jlink-options", JLINK_OPTIONS.joinToString(" ")))
        }

        /**
         * A Windows file name for the exe from the project name: characters Windows (or jpackage) refuses are
         * dropped, and an empty or reserved result becomes [FALLBACK_NAME].
         */
        fun exeName(projectName: String): String {
            val cleaned = projectName.filter { it.isLetterOrDigit() || it in " -_.()" }.trim().trimEnd('.').trim()
            return if (cleaned.isEmpty() || RESERVED.matches(cleaned)) FALLBACK_NAME else cleaned
        }

        /**
         * A version jpackage accepts on Windows: up to three dot-separated numbers (major, minor 0..255, build
         * 0..65535) from the start of [version], e.g. `2.1.0-beta` gives `2.1.0`; [FALLBACK_VERSION] when none.
         */
        fun version(version: String): String {
            val parts = Regex("^\\s*v?(\\d+(?:\\.\\d+){0,2})").find(version)?.groupValues?.get(1)?.split('.')
                ?: return FALLBACK_VERSION
            val limits = listOf(255L, 255L, 65535L)
            return parts.mapIndexed { i, p -> p.toBigInteger().min(limits[i].toBigInteger()).toString() }.joinToString(".")
        }

        /** Replaces each file under [runtime]`/bin` with the same file from [jdkHome]`/bin` when it exists there (the signed copy). */
        fun installSignedNatives(runtime: File, jdkHome: File): Int {
            val bin = File(runtime, "bin")
            val jdkBin = File(jdkHome, "bin")
            return bin.walkTopDown().filter { it.isFile }.count { file ->
                val signed = File(jdkBin, file.relativeTo(bin).path)
                signed.isFile && signed.canonicalFile != file.canonicalFile && run { signed.copyTo(file, overwrite = true); true }
            }
        }

        /**
         * Deletes what an earlier Windows export left in [outputDir] to start the game: `run-game.bat`, the root
         * `skate-game.jar`, `run-debug.bat`, and a jpackage launcher (`app/`, `runtime/` and the root `.exe` files,
         * only when `app/` carries [APP_MARKER]). The pack and settings stay.
         */
        fun removeLauncher(outputDir: File) {
            listOf(ProjectExporter.LAUNCHER, ProjectExporter.DEBUG_LAUNCHER, ProjectExporter.GAME_JAR).forEach { forceDelete(File(outputDir, it)) }
            val app = File(outputDir, APP_DIR)
            if (!File(app, APP_MARKER).isFile) return
            forceDelete(app)
            forceDelete(File(outputDir, RUNTIME_DIR))
            outputDir.listFiles { f -> f.isFile && f.extension.equals("exe", ignoreCase = true) }.orEmpty().forEach(::forceDelete)
        }

        /**
         * Deletes [file] or folder, read-only files included: jpackage writes the exe and jlink the runtime's
         * `legal/` files read-only, and Windows refuses to delete those. Throws when something stays.
         */
        fun forceDelete(file: File) {
            if (!file.exists()) return
            file.walkBottomUp().forEach { it.setWritable(true); it.delete() }
            if (file.exists()) throw java.io.IOException("Could not delete ${file.path} (is the game still running?)")
        }
    }
}
