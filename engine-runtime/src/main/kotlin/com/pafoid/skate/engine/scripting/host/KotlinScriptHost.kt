package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.SkateScript
import com.pafoid.skate.engine.scripting.completion.ApiCompletionProvider
import com.pafoid.skate.engine.scripting.completion.CompletionProvider
import com.pafoid.skate.engine.scripting.completion.LanguageProfiles
import com.pafoid.skate.engine.utils.Hashing
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.script.experimental.api.CompiledScript
import kotlin.script.experimental.api.ResultValue
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.ScriptDiagnostic
import kotlin.script.experimental.api.ScriptEvaluationConfiguration
import kotlin.script.experimental.api.SourceCode
import kotlin.script.experimental.api.baseClass
import kotlin.script.experimental.api.compilerOptions
import kotlin.script.experimental.api.defaultImports
import kotlin.script.experimental.api.valueOrNull
import kotlin.script.experimental.api.with
import kotlin.script.experimental.host.ScriptingHostConfiguration
import kotlin.script.experimental.host.toScriptSource
import kotlin.script.experimental.jvm.BasicJvmScriptEvaluator
import kotlin.script.experimental.jvm.CompiledJvmScriptsCache
import kotlin.script.experimental.jvm.baseClassLoader
import kotlin.script.experimental.jvm.compilationCache
import kotlin.script.experimental.jvm.dependenciesFromClassContext
import kotlin.script.experimental.jvm.jvm
import kotlin.script.experimental.jvm.loadDependencies
import kotlin.script.experimental.jvm.updateClasspath
import kotlin.script.experimental.jvmhost.BasicJvmScriptingHost
import kotlin.script.experimental.jvmhost.CompiledScriptJarsCache
import kotlin.script.experimental.jvmhost.JvmScriptCompiler

/**
 * Compiles `.kts` files whose body registers lifecycle callbacks on [SkateScript].
 * Compiled scripts are cached in memory by content hash and, when [cacheDir] returns a folder, on disk.
 * Compiles are serialized, so callers on several threads are safe; each one blocks for seconds when cold.
 * Scripts compile against the project's game [module] when there is one; its key is part of every cache key.
 */
class KotlinScriptHost(
    private val cacheDir: () -> File? = { null },
    sharedCacheDir: File? = SharedScriptCache.configuredDir(),
    private val module: () -> ScriptModule? = { null },
) : ScriptHost {

    override val language = ScriptLanguage.KOTLIN
    override val fileExtensions = ScriptLanguage.KOTLIN.extensions

    private val compilationConfiguration = ScriptCompilationConfiguration {
        baseClass(SkateScript::class)
        defaultImports(*DEFAULT_IMPORTS.toTypedArray())
        // The engine is built for JVM 17; scripts must match to call its inline API (`getComponent<T>()`).
        compilerOptions(*COMPILER_OPTIONS.toTypedArray())
        jvm {
            dependenciesFromClassContext(SkateScript::class, wholeClasspath = true)
        }
    }

    /** Key of the module the compile in progress binds to; set under [EmbeddedKotlinCompiler.lock]. */
    @Volatile
    private var compilingModuleKey: String? = null

    private val jarsCache = CompiledScriptJarsCache { script, _ ->
        File(cacheDir()!!.apply { mkdirs() }, compiledJarName(script.text, compilingModuleKey))
    }

    private val sharedCache: SharedScriptCache? = sharedCacheDir?.let {
        SharedScriptCache.create(it, (listOf(SkateScript::class.java.name) + DEFAULT_IMPORTS + COMPILER_OPTIONS).joinToString(";"))
    }

    private val diskCache = object : CompiledJvmScriptsCache {
        override fun get(script: SourceCode, scriptCompilationConfiguration: ScriptCompilationConfiguration): CompiledScript? {
            val project = cacheDir()
            if (project != null) jarsCache.get(script, scriptCompilationConfiguration)?.let { diskCacheHits++; return it }
            val text = cacheText(script.text, compilingModuleKey)
            val shared = sharedCache?.get(text) ?: return null
            // The export cooks from the project's cache folder, so a shared hit must leave the jar there too.
            if (project != null && !copyIntoProjectCache(sharedCache.jarFor(text), File(project, compiledJarName(script.text, compilingModuleKey)))) {
                return null
            }
            sharedCacheHits++
            return shared
        }

        override fun store(
            compiledScript: CompiledScript,
            script: SourceCode,
            scriptCompilationConfiguration: ScriptCompilationConfiguration,
        ) {
            if (cacheDir() != null) jarsCache.store(compiledScript, script, scriptCompilationConfiguration)
            sharedCache?.store(cacheText(script.text, compilingModuleKey), compiledScript)
        }
    }

    private fun copyIntoProjectCache(from: File, to: File): Boolean = try {
        to.parentFile.mkdirs()
        from.copyTo(to, overwrite = true)
        true
    } catch (_: Exception) {
        false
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

    /** Compiles read back from [cacheDir] instead of running the compiler. */
    @Volatile
    var diskCacheHits = 0
        private set

    /** Compiles read back from the shared cache folder (`skate.scripts.compileCache`). */
    @Volatile
    var sharedCacheHits = 0
        private set

    /** Compile requests that missed the memory cache, disk cache hits included. */
    @Volatile
    var compilations = 0
        private set

    override val completionProvider: CompletionProvider by lazy { ApiCompletionProvider(LanguageProfiles.KOTLIN) }

    override fun load(source: ScriptSource): ScriptLoadResult = compile(source, useCache = true)

    override fun reload(source: ScriptSource): ScriptLoadResult = compile(source, useCache = false)

    private fun compile(source: ScriptSource, useCache: Boolean): ScriptLoadResult {
        val module = module()
        val key = Hashing.sha256(cacheText(source.text, module?.key))
        if (useCache) memoryCache[key]?.let { return ScriptLoadResult.Success(factoryFor(source.path, it, module)) }
        return synchronized(EmbeddedKotlinCompiler.lock) {
            memoryCache[key].takeIf { useCache }?.let { ScriptLoadResult.Success(factoryFor(source.path, it, module)) }
                ?: compileLocked(source, key, module)
        }
    }

    private fun compileLocked(source: ScriptSource, key: String, module: ScriptModule?): ScriptLoadResult {
        return try {
            compilations++
            compilingModuleKey = module?.key
            val code = source.text.toScriptSource(source.path)
            val result = runBlocking { host.compiler(code, configurationFor(module)) }
            val compiled = result.valueOrNull()
            if (compiled == null) {
                ScriptLoadResult.Failure(errorsOf(source.path, result.reports))
            } else {
                memoryCache[key] = compiled
                ScriptLoadResult.Success(factoryFor(source.path, compiled, module))
            }
        } catch (t: Throwable) {
            ScriptLoadResult.Failure(listOf(ScriptError(source.path, null, null, t.message ?: t.toString(), t)))
        } finally {
            compilingModuleKey = null
        }
    }

    private fun configurationFor(module: ScriptModule?): ScriptCompilationConfiguration =
        if (module == null) compilationConfiguration else compilationConfiguration.with { updateClasspath(listOf(module.jar)) }

    /**
     * With a module, its loader is the parent of the script's classes. It already reaches the engine, so the
     * dependencies are not loaded again (a loader over the classpath would hold the module jar open on Windows).
     */
    private fun evaluationFor(module: ScriptModule?): ScriptEvaluationConfiguration =
        if (module == null) {
            ScriptEvaluationConfiguration {}
        } else {
            ScriptEvaluationConfiguration {
                jvm {
                    baseClassLoader(module.classLoader)
                    loadDependencies(false)
                }
            }
        }

    private fun factoryFor(path: String, compiled: CompiledScript, module: ScriptModule?) = object : ScriptFactory {
        override fun instantiate(): Script {
            val result = runBlocking { host.evaluator(compiled, evaluationFor(module)) }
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

    private companion object {
        val DEFAULT_IMPORTS = listOf("com.pafoid.skate.engine.scripting.api.*", "org.joml.Vector3f", "org.joml.Vector4f")
        val COMPILER_OPTIONS = listOf("-jvm-target", "17")
    }
}

/** File name of [source]'s compiled jar in a [KotlinScriptHost] cache folder; the export cooks from it. */
internal fun compiledJarName(source: String, moduleKey: String? = null): String = "${Hashing.sha256(cacheText(source, moduleKey))}.jar"

/** What a compiled script's cache keys hash: the source, and the game module it was compiled against. */
private fun cacheText(source: String, moduleKey: String?): String = if (moduleKey == null) source else "module:$moduleKey\n$source"

class ScriptInstantiationException(val errors: List<ScriptError>) : RuntimeException(errors.joinToString("; "))
