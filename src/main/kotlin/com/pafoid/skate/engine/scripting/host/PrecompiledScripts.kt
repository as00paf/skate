package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.SkateScript
import com.pafoid.skate.engine.utils.Hashing
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.lang.reflect.InvocationTargetException
import java.util.jar.JarInputStream

/**
 * Kotlin scripts compiled at export (TLG-12 §6 slice 9, SCR-19). The pack holds [INDEX_PATH], a table from the SHA-256
 * of a script's source to its script class, and one compiled artifact per script at [artifactPath]: a jar of class
 * files on desktop, a dex file once Android converts them (AND-3). Keyed by source content, so the same text at two
 * paths is cooked once and an edited source never runs a stale class.
 */
object PrecompiledScripts {
    /** Pack paths; not project paths (projects have no top-level `skate/` folder). */
    const val DIR = "skate/scripts"
    const val INDEX_PATH = "$DIR/index.json"

    private val json = Json { prettyPrint = false }
    private val serializer = MapSerializer(String.serializer(), String.serializer())

    fun keyOf(source: String): String = Hashing.sha256(source)

    fun artifactPath(key: String, extension: String): String = "$DIR/$key.$extension"

    fun encodeIndex(index: Map<String, String>): ByteArray = json.encodeToString(serializer, index.toSortedMap()).toByteArray(Charsets.UTF_8)

    fun decodeIndex(bytes: ByteArray): Map<String, String> = json.decodeFromString(serializer, bytes.toString(Charsets.UTF_8))
}

/**
 * The seam between a precompiled script's bytes and its class (TLG-12 §6 slice 9). [JvmScriptLoader] reads the jars
 * the desktop export writes; Android supplies a dex loader (`InMemoryDexClassLoader`, AND-3) reading `.dex` artifacts.
 */
interface ScriptLoader {
    /** Extension of the artifacts this loader reads (`jar`, `dex`). */
    val extension: String

    /** The class [className] from [artifact]; its dependencies resolve against the engine's own classes. */
    fun loadClass(artifact: ByteArray, className: String): Class<*>
}

/** Loads script classes from an in-memory jar, without temporary files and without the Kotlin compiler. */
object JvmScriptLoader : ScriptLoader {
    override val extension = "jar"

    override fun loadClass(artifact: ByteArray, className: String): Class<*> =
        JarBytesClassLoader(artifact, SkateScript::class.java.classLoader).loadClass(className)

    private class JarBytesClassLoader(jar: ByteArray, parent: ClassLoader) : ClassLoader(parent) {
        private val classes: Map<String, ByteArray> = HashMap<String, ByteArray>().also { out ->
            JarInputStream(ByteArrayInputStream(jar)).use { input ->
                generateSequence { input.nextJarEntry }.filter { it.name.endsWith(".class") }.forEach { entry ->
                    out[entry.name.removeSuffix(".class").replace('/', '.')] = input.readBytes()
                }
            }
        }

        override fun findClass(name: String): Class<*> {
            val bytes = classes[name] ?: throw ClassNotFoundException(name)
            return defineClass(name, bytes, 0, bytes.size)
        }
    }
}

/**
 * Runs `.kts` scripts from the classes an export precompiled (SCR-19): no compiler at run time, the same
 * [SkateScript] instances as [KotlinScriptHost]. [readBytes] reads pack paths (the exported game's `AssetPaths`).
 * A script without a precompiled class (the editor, a project never exported, a source edited after export) goes to
 * [fallback], the runtime compiler on desktop; without one (Android) it fails with an error naming the script.
 */
class PrecompiledKotlinScriptHost(
    private val readBytes: (String) -> ByteArray?,
    private val loader: ScriptLoader = JvmScriptLoader,
    private val fallback: ScriptHost? = null,
) : ScriptHost {
    override val language = ScriptLanguage.KOTLIN
    override val fileExtensions = ScriptLanguage.KOTLIN.extensions
    override val completionProvider get() = fallback?.completionProvider

    /** Read once found; a missing index is read again later, since the game opens its pack after the systems start. */
    @Volatile
    private var index: Map<String, String>? = null

    /** Scripts this host served from precompiled classes. */
    @Volatile
    var precompiledLoads = 0
        private set

    private fun index(): Map<String, String>? = index ?: readBytes(PrecompiledScripts.INDEX_PATH)
        ?.let { runCatching { PrecompiledScripts.decodeIndex(it) }.getOrNull() }
        ?.also { index = it }

    override fun load(source: ScriptSource): ScriptLoadResult {
        val key = PrecompiledScripts.keyOf(source.text)
        val className = index()?.get(key)
            ?: return fallback?.load(source) ?: failure(source.path, "Script was not precompiled at export; export the game again")
        val artifact = readBytes(PrecompiledScripts.artifactPath(key, loader.extension))
            ?: return failure(source.path, "Precompiled script ${PrecompiledScripts.artifactPath(key, loader.extension)} is missing from the pack")
        return try {
            val type = loader.loadClass(artifact, className)
            precompiledLoads++
            ScriptLoadResult.Success(factory(source.path, type))
        } catch (t: Throwable) {
            failure(source.path, "Cannot load precompiled script class $className: ${t.message ?: t}", t)
        }
    }

    /** Hot reload compiles the edited source; precompiled classes never change at run time. */
    override fun reload(source: ScriptSource): ScriptLoadResult = fallback?.reload(source) ?: load(source)

    override fun close() {
        fallback?.close()
    }

    private fun failure(path: String, message: String, cause: Throwable? = null) =
        ScriptLoadResult.Failure(listOf(ScriptError(path, null, null, message, cause)))

    /** The script body runs in its class's constructor, as when the Kotlin scripting evaluator creates it. */
    private fun factory(path: String, type: Class<*>) = object : ScriptFactory {
        override fun instantiate(): Script {
            val constructor = type.constructors.singleOrNull()
                ?: throw ScriptInstantiationException(listOf(ScriptError(path, null, null, "Script class ${type.name} has ${type.constructors.size} constructors")))
            val args = constructor.parameterTypes.map { p ->
                if (p == Array<String>::class.java) emptyArray<String>()
                else throw ScriptInstantiationException(listOf(ScriptError(path, null, null, "Script class ${type.name} needs a ${p.simpleName}")))
            }
            val instance = try {
                constructor.newInstance(*args.toTypedArray())
            } catch (e: InvocationTargetException) {
                val cause = e.targetException
                throw ScriptInstantiationException(listOf(ScriptError(path, null, null, cause.message ?: cause.toString(), cause)))
            }
            return instance as? SkateScript
                ?: throw ScriptInstantiationException(listOf(ScriptError(path, null, null, "Script is not a SkateScript")))
        }
    }
}
