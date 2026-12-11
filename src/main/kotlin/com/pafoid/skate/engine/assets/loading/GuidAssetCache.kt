package com.pafoid.skate.engine.assets.loading

import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ReferenceResolver
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Process-wide access to one kind of asset file by GUID or path (AST-74), read through [AssetPaths]: the project folder
 * in the editor, the pack in an exported game. Each asset is decoded once with [decode] and cached, failures included,
 * until it changes; [version] grows on every change so users rebuild. A different project or pack drops everything.
 *
 * Hot reload: [poll] (from `AssetsManager.pollHotReload`) checks the editor files read so far; a changed file, stable
 * for two checks, is dropped from the cache and read again on the next [get].
 */
open class GuidAssetCache<T : Any>(private val extension: String, private val decode: (ByteArray) -> T) {
    /** Milliseconds between hot-reload checks. */
    var pollIntervalMs: Long = 500
    var clock: () -> Long = System::currentTimeMillis

    private val cache = ConcurrentHashMap<String, Result<T>>()
    private val versions = ConcurrentHashMap<String, Long>()
    private val reloader = AssetReloader()
    private var contextKey: Any? = null
    private var resolver: ReferenceResolver? = null
    private var lastPoll = Long.MIN_VALUE

    /** The asset [reference] names, or null (blank, unknown GUID, missing, malformed or newer file). */
    fun get(reference: String, paths: AssetPaths): T? = load(reference, paths)?.getOrNull()

    /** Why [reference] cannot be loaded, or null when it loads (or is blank). */
    fun failure(reference: String, paths: AssetPaths): String? =
        load(reference, paths)?.exceptionOrNull()?.let { it.message ?: it::class.simpleName.orEmpty() }

    fun version(reference: String): Long = versions[reference] ?: 0L

    /** Forgets [reference] so the next [get] reads it again, and bumps its [version]. */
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

    /** Checks the watched editor files; returns the references invalidated. */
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
        cache[reference]?.let { return it }
        val result = runCatching { read(reference, paths, resolver) }
        cache[reference] = result
        return result
    }

    @Synchronized
    private fun resolverFor(paths: AssetPaths): ReferenceResolver {
        val key: Any? = paths.projectRoot?.absolutePath ?: paths.pack?.takeIf { it.initialized }
        resolver?.takeIf { contextKey == key }?.let { return it }
        clear()
        contextKey = key
        return ReferenceResolver(paths).also { resolver = it }
    }

    private fun read(reference: String, paths: AssetPaths, resolver: ReferenceResolver): T {
        val path = resolver.resolve(reference) ?: error("unknown asset $reference")
        editorFile(path, paths)?.let { file -> synchronized(this) { reloader.watch(reference, file) { invalidate(reference) } } }
        val bytes = paths.readBytes(path) ?: error("no .$extension at $path")
        return decode(bytes)
    }

    /** The project file behind [path] in the editor (watched); null in an exported game. */
    private fun editorFile(path: String, paths: AssetPaths): File? {
        if (paths.projectRoot == null) return null
        return File(paths.absolute(path)).takeIf { it.isFile && it.isAbsolute }
    }
}
