package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.SkateScript
import com.pafoid.skate.engine.utils.Hashing
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.lang.reflect.Field
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

/**
 * Kotlin scripts compiled at export. The pack holds [INDEX_PATH], a table from the SHA-256
 * of a script's source to its script class, and one compiled artifact per script at [artifactPath]: a jar of class
 * files on desktop, a dex file once Android converts them. Keyed by source content, so the same text at two
 * paths is cooked once and an edited source never runs a stale class.
 */
object PrecompiledScripts {
    /** Pack paths; not project paths (projects have no top-level `skate/` folder). */
    const val DIR = "skate/scripts"
    const val INDEX_PATH = "$DIR/index.json"

    private val json = Json
    private val serializer = MapSerializer(String.serializer(), String.serializer())

    fun keyOf(source: String): String = Hashing.sha256(source)

    fun artifactPath(key: String, extension: String): String = "$DIR/$key.$extension"

    fun encodeIndex(index: Map<String, String>): ByteArray = json.encodeToString(serializer, index.toSortedMap()).toByteArray(Charsets.UTF_8)

    fun decodeIndex(bytes: ByteArray): Map<String, String> = json.decodeFromString(serializer, bytes.toString(Charsets.UTF_8))
}

/**
 * The seam between a precompiled script's bytes and its class. [JvmScriptLoader] reads the jars
 * the desktop export writes; Android supplies a dex loader (`InMemoryDexClassLoader`) reading `.dex` artifacts.
 */
interface ScriptLoader {
    val extension: String

    /** Dependencies resolve against the engine's own classes. */
    fun loadClass(artifact: ByteArray, className: String): Class<*>

    /**
     * True when every script of this source can run on [type], a class [loadClass] gave: nothing in it is static and
     * changes. False when that is not known; each script then gets classes of its own.
     */
    fun isShareable(type: Class<*>): Boolean = false
}

/** Loads script classes from an in-memory jar, without temporary files and without the Kotlin compiler. */
object JvmScriptLoader : ScriptLoader {
    override val extension = "jar"

    override fun loadClass(artifact: ByteArray, className: String): Class<*> =
        JarBytesClassLoader(artifact, SkateScript::class.java.classLoader).loadClass(className)

    /** Also links the classes, which their first use would do on the main thread. */
    override fun isShareable(type: Class<*>): Boolean {
        val loader = type.classLoader as? JarBytesClassLoader ?: return false
        val classes = loader.classNames.map { Class.forName(it, false, loader) }
        val shareable = classes.none { c -> c.declaredFields.any { Modifier.isStatic(it.modifiers) && !isFixed(it) } }
        if (shareable) classes.forEach { Class.forName(it.name, true, loader) }
        return shareable
    }

    /** What the compiler adds for `when` and enums never changes; an `object` or an enum entry may hold anything. */
    private fun isFixed(field: Field): Boolean = field.isSynthetic ||
        (Modifier.isFinal(field.modifiers) && (field.type.isPrimitive || field.type == String::class.java))
}

/**
 * Runs `.kts` scripts from the classes an export precompiled: no compiler at run time, the same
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

    @Volatile
    var precompiledLoads = 0
        private set

    /** By source key, those every script can run on ([ScriptLoader.isShareable]). */
    private val shared = ConcurrentHashMap<String, Class<*>>()

    private fun index(): Map<String, String>? = index ?: readBytes(PrecompiledScripts.INDEX_PATH)
        ?.let { runCatching { PrecompiledScripts.decodeIndex(it) }.getOrNull() }
        ?.also { index = it }

    override fun load(source: ScriptSource): ScriptLoadResult {
        val key = PrecompiledScripts.keyOf(source.text)
        shared[key]?.let { return ScriptLoadResult.Success(factory(source.path, it)) }
        val className = index()?.get(key)
            ?: return fallback?.load(source) ?: failure(source.path, "Script was not precompiled at export; export the game again")
        val artifact = readBytes(PrecompiledScripts.artifactPath(key, loader.extension))
            ?: return failure(source.path, "Precompiled script ${PrecompiledScripts.artifactPath(key, loader.extension)} is missing from the pack")
        return try {
            val type = loader.loadClass(artifact, className)
            precompiledLoads++
            if (loader.isShareable(type)) shared[key] = type
            ScriptLoadResult.Success(factory(source.path, type))
        } catch (t: Throwable) {
            failure(source.path, "Cannot load precompiled script class $className: ${t.message ?: t}", t)
        }
    }

    /** Hot reload compiles the edited source; precompiled classes never change at run time. */
    override fun reload(source: ScriptSource): ScriptLoadResult = fallback?.reload(source) ?: load(source)

    override fun close() {
        shared.clear()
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
