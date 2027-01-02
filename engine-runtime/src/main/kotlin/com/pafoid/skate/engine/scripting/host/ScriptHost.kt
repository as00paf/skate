package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.completion.CompletionProvider
import java.util.ServiceConfigurationError
import java.util.ServiceLoader

/** The script languages and the source extensions their hosts run (lower case, no dot). */
enum class ScriptLanguage(val extensions: Set<String>) {
    KOTLIN(setOf("kts")),
    TYPESCRIPT(setOf("ts", "js")),
    LUA(setOf("lua"));

    companion object {
        /** Every script source extension: exports always pack these files (scripts are loaded by path at run time). */
        val ALL_EXTENSIONS: Set<String> = entries.flatMapTo(LinkedHashSet()) { it.extensions }
    }
}

data class ScriptSource(val path: String, val text: String)

data class ScriptError(
    val path: String,
    val line: Int?,
    val column: Int?,
    val message: String,
    val cause: Throwable? = null,
) {
    override fun toString(): String = buildString {
        append(path)
        if (line != null) append(':').append(line)
        if (column != null) append(':').append(column)
        append(": ").append(message)
    }
}

/** A script instance holding resources (a JavaScript context) that a project script releases without `onDestroy`. */
interface DisposableScript {
    fun dispose()
}

interface ScriptFactory {
    fun instantiate(): Script
}

sealed interface ScriptLoadResult {
    data class Success(val factory: ScriptFactory) : ScriptLoadResult
    data class Failure(val errors: List<ScriptError>) : ScriptLoadResult
}

interface ScriptHost {
    val language: ScriptLanguage
    val fileExtensions: Set<String>

    /** Compiles (with caching) and returns a factory. Must never throw. */
    fun load(source: ScriptSource): ScriptLoadResult

    /** Ignores caches (hot reload). */
    fun reload(source: ScriptSource): ScriptLoadResult = load(source)

    val completionProvider: CompletionProvider? get() = null

    fun close() {}
}

/**
 * A host built on its first use. The Kotlin compiler host is the runtime fallback of precompiled scripts; building it
 * names the compiler's classes, which an exported Android game does not carry, so it is built only when a script
 * needs compiling.
 */
class LazyScriptHost(
    override val language: ScriptLanguage,
    override val fileExtensions: Set<String> = language.extensions,
    create: () -> ScriptHost,
) : ScriptHost {
    private val host = lazy(create)

    @Volatile
    private var closed = false

    override fun load(source: ScriptSource): ScriptLoadResult = open()?.load(source) ?: closedHostFailure(source)

    override fun reload(source: ScriptSource): ScriptLoadResult = open()?.reload(source) ?: closedHostFailure(source)

    /** Null once closed: a load still queued then must not build a host nobody closes. */
    private fun open(): ScriptHost? {
        if (closed) return null
        val opened = host.value
        if (closed) opened.close()
        return opened
    }

    override val completionProvider: CompletionProvider? get() = host.value.completionProvider

    override fun close() {
        closed = true
        if (host.isInitialized()) host.value.close()
    }
}

internal fun closedHostFailure(source: ScriptSource): ScriptLoadResult {
    val message = "The project was closed before the script loaded"
    return ScriptLoadResult.Failure(listOf(ScriptError(source.path, null, null, message)))
}

class ScriptHostRegistry {
    private val hosts = mutableMapOf<String, ScriptHost>()

    /** Returns the hosts [host] replaced for all of their extensions, which the caller may close. */
    fun register(host: ScriptHost): List<ScriptHost> {
        val before = hosts.values.distinct()
        host.fileExtensions.forEach { hosts[it.lowercase().removePrefix(".")] = host }
        val after = hosts.values.toSet()
        return before.filter { it !in after }
    }

    /**
     * Registers every [ScriptHost] the platform lists as a `java.util.ServiceLoader` service (the desktop lists
     * `TypeScriptHost`), each a fresh instance this registry owns. A host that fails to load (a missing runtime, a
     * bad service entry) is skipped and passed to [onError]. Returns the hosts registered.
     */
    fun registerDiscovered(
        loader: ClassLoader? = ScriptHost::class.java.classLoader,
        onError: (Throwable) -> Unit = {},
    ): List<ScriptHost> {
        val found = mutableListOf<ScriptHost>()
        val providers = ServiceLoader.load(ScriptHost::class.java, loader).iterator()
        var failures = 0
        while (failures < MAX_DISCOVERY_FAILURES) {
            val host = try {
                if (!providers.hasNext()) break
                providers.next()
            } catch (e: ServiceConfigurationError) {
                failures++
                onError(e)
                continue
            } catch (e: LinkageError) {
                failures++
                onError(e)
                continue
            }
            register(host)
            found += host
        }
        return found
    }

    fun hostFor(path: String): ScriptHost? = hosts[path.substringAfterLast('.', "").lowercase()]

    fun completionProviderFor(path: String): CompletionProvider? = hostFor(path)?.completionProvider

    fun closeAll() = hosts.values.distinct().forEach { it.close() }
}

/** Gives up on a service file whose entries keep failing, so a broken one cannot stall the scripting system. */
private const val MAX_DISCOVERY_FAILURES = 16
