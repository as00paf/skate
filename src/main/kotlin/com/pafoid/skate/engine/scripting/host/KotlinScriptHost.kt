package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.scripting.completion.ApiCompletionProvider
import com.pafoid.skate.engine.scripting.completion.CompletionProvider
import com.pafoid.skate.engine.scripting.completion.LanguageProfiles
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.SkateScript
import com.pafoid.skate.engine.utils.Hashing
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.script.experimental.api.CompiledScript
import kotlin.script.experimental.api.ResultValue
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.ScriptDiagnostic
import kotlin.script.experimental.api.SourceCode
import kotlin.script.experimental.jvm.CompiledJvmScriptsCache
import kotlin.script.experimental.api.ScriptEvaluationConfiguration
import kotlin.script.experimental.api.baseClass
import kotlin.script.experimental.api.compilerOptions
import kotlin.script.experimental.api.defaultImports
import kotlin.script.experimental.api.valueOrNull
import kotlin.script.experimental.host.toScriptSource
import kotlin.script.experimental.jvm.BasicJvmScriptEvaluator
import kotlin.script.experimental.jvm.dependenciesFromClassContext
import kotlin.script.experimental.jvm.jvm
import kotlin.script.experimental.jvmhost.BasicJvmScriptingHost
import kotlin.script.experimental.jvmhost.CompiledScriptJarsCache
import kotlin.script.experimental.jvmhost.JvmScriptCompiler
import kotlin.script.experimental.host.ScriptingHostConfiguration
import kotlin.script.experimental.jvm.compilationCache
import kotlinx.coroutines.runBlocking

/**
 * Compiles `.kts` files whose body registers lifecycle callbacks on [SkateScript].
 * Compiled scripts are cached in memory by content hash and, when [cacheDir] returns a folder, on disk.
 * Compiles are serialized, so callers on several threads are safe; each one blocks for seconds when cold.
 */
class KotlinScriptHost(private val cacheDir: () -> File? = { null }) : ScriptHost {

    override val language = ScriptLanguage.KOTLIN
    override val fileExtensions = ScriptLanguage.KOTLIN.extensions

    private val compilationConfiguration = ScriptCompilationConfiguration {
        baseClass(SkateScript::class)
        defaultImports(
            "com.pafoid.skate.engine.scripting.api.*",
            "org.joml.Vector3f",
            "org.joml.Vector4f",
        )
        // The engine is built for JVM 17; scripts must match to call its inline API (`getComponent<T>()`).
        compilerOptions("-jvm-target", "17")
        jvm {
            dependenciesFromClassContext(SkateScript::class, wholeClasspath = true)
        }
    }

    private val jarsCache = CompiledScriptJarsCache { script, _ ->
        File(cacheDir()!!.apply { mkdirs() }, compiledJarName(script.text))
    }

    /** Skips the disk while [cacheDir] is null (no project open). */
    private val diskCache = object : CompiledJvmScriptsCache {
        override fun get(script: SourceCode, scriptCompilationConfiguration: ScriptCompilationConfiguration): CompiledScript? =
            if (cacheDir() == null) null else jarsCache.get(script, scriptCompilationConfiguration)?.also { diskCacheHits++ }

        override fun store(
            compiledScript: CompiledScript,
            script: SourceCode,
            scriptCompilationConfiguration: ScriptCompilationConfiguration,
        ) {
            if (cacheDir() != null) jarsCache.store(compiledScript, script, scriptCompilationConfiguration)
        }
    }

    private val host = BasicJvmScriptingHost(
        compiler = JvmScriptCompiler(
            ScriptingHostConfiguration {
                jvm { compilationCache(diskCache) }
            }
        ),
        evaluator = BasicJvmScriptEvaluator(),
    )

    private val memoryCache = ConcurrentHashMap<String, CompiledScript>()
    private val compileLock = Any()

    /** Compiles read back from [cacheDir] instead of running the compiler. */
    @Volatile
    var diskCacheHits = 0
        private set

    /** Compile requests that missed the memory cache, disk cache hits included. */
    @Volatile
    var compilations = 0
        private set

    override val completionProvider: CompletionProvider by lazy { ApiCompletionProvider(LanguageProfiles.KOTLIN) }

    override fun load(source: ScriptSource): ScriptLoadResult = compile(source, useCache = true)

    override fun reload(source: ScriptSource): ScriptLoadResult = compile(source, useCache = false)

    private fun compile(source: ScriptSource, useCache: Boolean): ScriptLoadResult {
        val key = Hashing.sha256(source.text)
        if (useCache) memoryCache[key]?.let { return ScriptLoadResult.Success(factoryFor(source.path, it)) }
        return synchronized(compileLock) {
            memoryCache[key].takeIf { useCache }?.let { ScriptLoadResult.Success(factoryFor(source.path, it)) }
                ?: compileLocked(source, key)
        }
    }

    private fun compileLocked(source: ScriptSource, key: String): ScriptLoadResult {
        return try {
            compilations++
            val code = source.text.toScriptSource(source.path)
            val result = runBlocking { host.compiler(code, compilationConfiguration) }
            val compiled = result.valueOrNull()
            if (compiled == null) {
                ScriptLoadResult.Failure(errorsOf(source.path, result.reports))
            } else {
                memoryCache[key] = compiled
                ScriptLoadResult.Success(factoryFor(source.path, compiled))
            }
        } catch (t: Throwable) {
            ScriptLoadResult.Failure(listOf(ScriptError(source.path, null, null, t.message ?: t.toString(), t)))
        }
    }

    private fun factoryFor(path: String, compiled: CompiledScript) = object : ScriptFactory {
        override fun instantiate(): Script {
            val result = runBlocking { host.evaluator(compiled, ScriptEvaluationConfiguration {}) }
            val evaluation = result.valueOrNull()
                ?: throw ScriptInstantiationException(errorsOf(path, result.reports))
            when (val value = evaluation.returnValue) {
                is ResultValue.Error -> throw ScriptInstantiationException(
                    listOf(ScriptError(path, null, null, value.error.message ?: value.error.toString(), value.error))
                )
                else -> return value.scriptInstance as? SkateScript
                    ?: throw ScriptInstantiationException(listOf(ScriptError(path, null, null, "Script is not a SkateScript")))
            }
        }
    }

    private fun errorsOf(path: String, reports: List<ScriptDiagnostic>): List<ScriptError> {
        val errors = reports.filter { it.severity >= ScriptDiagnostic.Severity.ERROR }
        return errors.map {
            ScriptError(path, it.location?.start?.line, it.location?.start?.col, it.message, it.exception)
        }.ifEmpty { listOf(ScriptError(path, null, null, "Script compilation failed")) }
    }

    override fun close() = memoryCache.clear()
}

/** File name of [source]'s compiled jar in a [KotlinScriptHost] cache folder (the export cooks from it, SCR-19). */
internal fun compiledJarName(source: String): String = "${Hashing.sha256(source)}.jar"

class ScriptInstantiationException(val errors: List<ScriptError>) : RuntimeException(errors.joinToString("; "))
