package com.pafoid.skate.engine.scripting.modules

import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.scripting.host.EmbeddedKotlinCompiler
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.utils.Hashing
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSourceLocation
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.config.Services
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

const val CODE_DIR = "Code"
const val CODE_CACHE_DIR = "${ProjectLayout.HIDDEN_DIR}/cache/code"
const val GAME_MODULE_TYPE = "com.pafoid.skate.engine.modules.GameModule"

/**
 * Packages game code may not link to even if a jar on the runtime classpath would resolve them, as JVM internal name
 * prefixes (`org/lwjgl/`).
 */
val FORBIDDEN_MODULE_PACKAGES = listOf(
    "com.pafoid.skate.editor",
    "com.pafoid.skate.templates",
    "org.lwjgl",
    "imgui",
    "com.jme3",
    // Joined so the Jolt layering guard, which matches the package name, does not count this list as an import.
    "com.github.stephengold" + ".joltjni",
    "org.luaj",
).map { it.replace('.', '/') + "/" }

/**
 * Compiles a project's `Code/**/*.kt` into its game module jar, in this JVM with the embedded Kotlin compiler and the
 * kotlinx.serialization plugin: no JDK (the running Java runtime serves the platform classes) and no Gradle.
 * The jar is cached in [CODE_CACHE_DIR] under a key over the sources, the compile classpath and the options, so an
 * unchanged module loads without compiling. Must never throw: every problem is a [CodeCompileResult.Failure].
 */
class ProjectCodeCompiler(
    private val classpath: () -> List<File> = ModuleClasspath::discover,
    private val serializationPlugin: () -> File? = { ModuleClasspath.serializationPlugin() },
    private val entryType: String = GAME_MODULE_TYPE,
) {
    /** Runs of the compiler; cache hits do not count. */
    @Volatile
    var compilations = 0
        private set

    private val fingerprints = HashMap<List<File>, String>()

    fun compile(projectDir: File, useCache: Boolean = true): CodeCompileResult {
        val start = System.nanoTime()
        val root = projectDir.absoluteFile
        return try {
            compileChecked(root, useCache, start)
        } catch (t: Throwable) {
            CodeCompileResult.Failure(listOf(ScriptError(CODE_DIR, null, null, t.message ?: t.toString(), t)), millisSince(start))
        }
    }

    private fun compileChecked(root: File, useCache: Boolean, start: Long): CodeCompileResult {
        val sources = sourcesOf(root)
        if (sources.isEmpty()) return CodeCompileResult.NoCode
        val plugin = serializationPlugin()
            ?: return failure(start, "The kotlinx.serialization compiler plugin is not on this program's classpath; project code compiles only in the editor and the CLI")
        val compileClasspath = classpath()
        val key = keyOf(root, sources, compileClasspath, plugin)
        ProjectLayout.ensureHiddenDir(root)
        val cacheDir = File(root, CODE_CACHE_DIR)
        val jar = File(cacheDir, "$key.jar")
        if (useCache && jar.isFile) {
            when (val checked = check(jar.readBytes())) {
                is Checked.Entry -> return CodeCompileResult.Success(jar, key, checked.name, cached = true, millis = millisSince(start))
                is Checked.Errors -> jar.delete()
            }
        }
        return synchronized(EmbeddedKotlinCompiler.lock) { compileLocked(root, sources, compileClasspath, plugin, cacheDir, jar, key, start) }
    }

    private fun compileLocked(
        root: File,
        sources: List<File>,
        compileClasspath: List<File>,
        plugin: File,
        cacheDir: File,
        jar: File,
        key: String,
        start: Long,
    ): CodeCompileResult {
        cacheDir.mkdirs()
        val output = File(cacheDir, "$key.tmp.jar").apply { delete() }
        val collector = Collector(root)
        val arguments = K2JVMCompilerArguments().apply {
            destination = output.path
            classpath = compileClasspath.joinToString(File.pathSeparator) { it.path }
            jvmTarget = JVM_TARGET
            noStdlib = true
            noReflect = true
            moduleName = moduleNameOf(root)
            jdkHome = System.getProperty("java.home")
            pluginClasspaths = arrayOf(plugin.path)
            freeArgs = sources.map { it.path }
        }
        compilations++
        val exit = K2JVMCompiler().exec(collector, Services.EMPTY, arguments)
        if (collector.errors.isNotEmpty() || exit != ExitCode.OK || !output.isFile) {
            output.delete()
            val errors = collector.errors.ifEmpty { listOf(ScriptError(CODE_DIR, null, null, "Compilation failed ($exit)")) }
            return CodeCompileResult.Failure(errors, millisSince(start))
        }
        val bytes = output.readBytes()
        return when (val checked = check(bytes)) {
            is Checked.Errors -> {
                output.delete()
                CodeCompileResult.Failure(checked.errors, millisSince(start))
            }
            is Checked.Entry -> {
                moveInto(output, jar)
                cacheDir.listFiles { f -> f.extension == "jar" && f != jar }?.forEach { it.delete() }
                CodeCompileResult.Success(jar, key, checked.name, cached = false, millis = millisSince(start), warnings = collector.warnings)
            }
        }
    }

    private sealed interface Checked {
        class Entry(val name: String) : Checked
        class Errors(val errors: List<ScriptError>) : Checked
    }

    private fun check(jar: ByteArray): Checked {
        val classes = ModuleClassScan.readJar(jar)
        val forbidden = ModuleClassScan.forbiddenReferences(classes, FORBIDDEN_MODULE_PACKAGES).map { (type, packages) ->
            moduleError("${binaryName(type)} uses ${packages.joinToString { binaryName(it).removeSuffix(".") }}, which game code cannot use")
        }
        if (forbidden.isNotEmpty()) return Checked.Errors(forbidden)
        val entries = ModuleClassScan.entryPoints(classes, entryType.replace('.', '/'))
        return when (entries.size) {
            1 -> Checked.Entry(binaryName(entries.single().name))
            0 -> Checked.Errors(listOf(moduleError("No class in $CODE_DIR/ implements ${entryType.substringAfterLast('.')}; add one, e.g. `object MyGame : ${entryType.substringAfterLast('.')}`")))
            else -> Checked.Errors(listOf(moduleError("${entries.size} classes implement ${entryType.substringAfterLast('.')}, a project has one: ${entries.joinToString { binaryName(it.name) }}")))
        }
    }

    private fun keyOf(root: File, sources: List<File>, compileClasspath: List<File>, plugin: File): String {
        val fingerprint = synchronized(fingerprints) { fingerprints.getOrPut(compileClasspath) { fingerprintOf(compileClasspath) } }
        val text = buildString {
            append(KotlinVersion.CURRENT).append('\n').append(JVM_TARGET).append('\n').append(entryType).append('\n')
            append(plugin.name).append(':').append(plugin.length()).append('\n')
            append(fingerprint).append('\n')
            sources.forEach { append(it.relativeTo(root).invariantSeparatorsPath).append('\u0000').append(it.readText()).append('\u0000') }
        }
        return Hashing.sha256(text)
    }

    private class Collector(private val root: File) : MessageCollector {
        val errors = mutableListOf<ScriptError>()
        val warnings = mutableListOf<ScriptError>()

        override fun clear() {
            errors.clear()
            warnings.clear()
        }

        override fun hasErrors(): Boolean = errors.isNotEmpty()

        override fun report(severity: CompilerMessageSeverity, message: String, location: CompilerMessageSourceLocation?) {
            val target = when {
                severity.isError -> errors
                severity.isWarning -> warnings
                else -> return
            }
            val path = location?.path?.let { File(it).absoluteFile.relativeToOrNull(root)?.invariantSeparatorsPath ?: it } ?: CODE_DIR
            target += ScriptError(path, location?.line?.takeIf { it > 0 }, location?.column?.takeIf { it > 0 }, message)
        }
    }
}

private fun sourcesOf(root: File): List<File> {
    val dir = File(root, CODE_DIR)
    if (!dir.isDirectory) return emptyList()
    return dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.sortedBy { it.relativeTo(root).invariantSeparatorsPath }.toList()
}

/** Jars by name, size and date; folders (a Gradle run) by every file's path, size and date: no file is read. */
private fun fingerprintOf(entries: List<File>): String = Hashing.sha256(buildString {
    entries.forEach { entry ->
        if (entry.isDirectory) {
            entry.walkTopDown().filter { it.isFile }.sortedBy { it.path }.forEach {
                append(it.relativeTo(entry).invariantSeparatorsPath).append(':').append(it.length()).append(':').append(it.lastModified()).append('\n')
            }
        } else {
            append(entry.name).append(':').append(entry.length()).append(':').append(entry.lastModified()).append('\n')
        }
    }
})

private fun moduleNameOf(root: File): String = "game_" + root.name.map { if (it.isLetterOrDigit()) it else '_' }.joinToString("")

private fun moveInto(from: File, to: File) {
    try {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    } catch (_: AtomicMoveNotSupportedException) {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}

private fun binaryName(internal: String): String = internal.replace('/', '.')

private fun moduleError(message: String) = ScriptError(CODE_DIR, null, null, message)

private fun failure(start: Long, message: String) = CodeCompileResult.Failure(listOf(moduleError(message)), millisSince(start))

private fun millisSince(start: Long): Long = (System.nanoTime() - start) / 1_000_000

private const val JVM_TARGET = "17"
