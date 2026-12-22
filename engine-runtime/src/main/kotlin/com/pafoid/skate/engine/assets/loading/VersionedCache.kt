package com.pafoid.skate.engine.assets.loading

import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ReferenceResolver
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** [file] is the file on disk in the editor; null in an exported game, which reads from the pack. */
class CachedAssetSource(val reference: String, val paths: AssetPaths, val resolver: ReferenceResolver) {
    val path: String = resolver.resolve(reference) ?: error("unknown asset $reference")

    val file: File? =
        if (paths.projectRoot == null) null else File(paths.absolute(path)).takeIf { it.isFile && it.isAbsolute }
}

/**
 * Assets by GUID or path, read once and cached, failures included, until they change; [version] grows on every change.
 * A different project or pack drops everything. Hot reload waits for two stable checks.
 */
abstract class VersionedCache<T : Any> {
    var pollIntervalMs: Long = 500
    var clock: () -> Long = System::currentTimeMillis

    private val cache = ConcurrentHashMap<String, Result<T>>()
    private val versions = ConcurrentHashMap<String, Long>()
    private val reloader = AssetReloader()
    private var contextKey: Any? = null
    private var resolver: ReferenceResolver? = null
    private var lastPoll = Long.MIN_VALUE

    protected abstract fun read(source: CachedAssetSource): T

    /** Called by hot reload once the changed file is dropped from the cache. */
    protected open fun onChanged(file: File, resolver: ReferenceResolver) = Unit

    fun get(reference: String, paths: AssetPaths): T? = load(reference, paths)?.getOrNull()

    /** Null when it loads or is blank. */
    fun failure(reference: String, paths: AssetPaths): String? =
        load(reference, paths)?.exceptionOrNull()?.let { it.message ?: it::class.simpleName.orEmpty() }

    fun version(reference: String): Long = versions[reference] ?: 0L

    /** Bumps its [version]. */
    fun invalidate(reference: String) {
        cache.remove(reference)
        versions.merge(reference, 1L, Long::plus)
    }

    @Synchronized
    fun clear() {
        cache.clear()
        reloader.watchedKeys.toList().forEach(reloader::unwatch)
        versions.replaceAll { _, v -> v + 1 }
        contextKey = null
        resolver = null
        lastPoll = Long.MIN_VALUE
    }

    @Synchronized
    fun poll(paths: AssetPaths): List<String> {
        resolverFor(paths)
        val now = clock()
        if (!AssetReloader.isPollDue(lastPoll, now, pollIntervalMs)) return emptyList()
        lastPoll = now
        return reloader.poll()
    }

    private fun load(reference: String, paths: AssetPaths): Result<T>? {
        if (reference.isBlank()) return null
        val resolver = resolverFor(paths)
        return cache[reference] ?: runCatching {
            val source = CachedAssetSource(reference, paths, resolver)
            source.file?.let { file ->
                synchronized(this@VersionedCache) {
                    reloader.watch(reference, file) {
                        invalidate(reference)
                        onChanged(it, resolver)
                    }
                }
            }
            read(source)
        }.also { cache[reference] = it }
    }

    @Synchronized
    private fun resolverFor(paths: AssetPaths): ReferenceResolver {
        val key: Any? = paths.projectRoot?.absolutePath ?: paths.pack?.takeIf { it.initialized }
        resolver?.takeIf { contextKey == key }?.let { return it }
        clear()
        contextKey = key
        return ReferenceResolver(paths).also { resolver = it }
    }
}
