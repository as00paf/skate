package com.pafoid.skate.engine.assets.foliage

import com.pafoid.skate.engine.assets.loading.AssetReloader
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ReferenceResolver
import com.pafoid.skate.engine.render.vegetation.FoliageType
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * `.skfoliage` assets (AST-65, REN-29 §10) by GUID or path, read through [AssetPaths]: the project folder in the
 * editor, the pack in an exported game, `engine:` references from the engine. The returned type's own references (LOD
 * models, material, impostor, grass texture) are resolved to paths too, so loaders that read paths can use them, and
 * a blank impostor is filled with the baked one next to the asset when there is one ([FoliageImpostors]).
 *
 * Each type is decoded once and cached, failures included, until it changes; [version] grows on every change so
 * users rebuild. A different project or pack in [AssetPaths] drops everything.
 *
 * Hot reload: [poll] (from `AssetsManager.pollHotReload`) checks the editor files of the types used so far; a changed
 * file, stable for two checks, is dropped from the cache and its impostor is rebaked.
 */
object FoliageAssets {
    /** Milliseconds between hot-reload checks. */
    var pollIntervalMs: Long = 500
    var clock: () -> Long = System::currentTimeMillis

    private class Context(val key: Any?, val resolver: ReferenceResolver)

    private val cache = ConcurrentHashMap<String, Result<FoliageType>>()
    private val versions = ConcurrentHashMap<String, Long>()
    private val reloader = AssetReloader()
    private var context: Context? = null
    private var lastPoll = Long.MIN_VALUE

    /** The type [reference] names, or null (blank, unknown GUID, missing, malformed or newer file). */
    fun get(reference: String, paths: AssetPaths): FoliageType? = load(reference, paths)?.getOrNull()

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
        context = null
    }

    /** Checks the watched files (editor hot reload); returns the references invalidated. */
    @Synchronized
    fun poll(paths: AssetPaths): List<String> {
        contextFor(paths)
        val now = clock()
        if (lastPoll != Long.MIN_VALUE && now - lastPoll < pollIntervalMs) return emptyList()
        lastPoll = now
        return reloader.poll()
    }

    private fun load(reference: String, paths: AssetPaths): Result<FoliageType>? {
        if (reference.isBlank()) return null
        val resolver = contextFor(paths).resolver
        cache[reference]?.let { return it }
        val result = runCatching { read(reference, paths, resolver) }
        cache[reference] = result
        return result
    }

    @Synchronized
    private fun contextFor(paths: AssetPaths): Context {
        val key: Any? = paths.projectRoot?.absolutePath ?: paths.pack?.takeIf { it.initialized }
        context?.takeIf { it.key == key }?.let { return it }
        clear()
        return Context(key, ReferenceResolver(paths)).also { context = it }
    }

    private fun read(reference: String, paths: AssetPaths, resolver: ReferenceResolver): FoliageType {
        val path = resolver.resolve(reference) ?: error("unknown asset $reference")
        val text = paths.readText(path) ?: error("no .${FoliageType.EXTENSION} at $path")
        val type = resolved(FoliageType.fromJson(text), resolver)
        val file = editorFile(path, paths)
        if (file != null) {
            synchronized(this) {
                reloader.watch(reference, file) {
                    invalidate(reference)
                    runCatching { resolved(FoliageType.fromJson(it.readText()), resolver) }.getOrNull()
                        ?.let { fresh -> FoliageImpostors.bake(it, fresh, force = true) }
                }
            }
            FoliageImpostors.bake(file, type)
        }
        return type.copy(impostor = type.impostor.ifBlank { impostorPath(path, file, paths) })
    }

    /** [type] with its references as paths; an unknown GUID stays as it is (its loader reports it missing). */
    fun resolved(type: FoliageType, resolver: ReferenceResolver): FoliageType {
        fun r(ref: String) = if (ref.isBlank()) ref else resolver.resolve(ref) ?: ref
        return type.copy(
            lods = type.lods.map { it.copy(model = r(it.model)) },
            material = r(type.material),
            impostor = r(type.impostor),
            grass = type.grass.copy(texture = r(type.grass.texture)),
        )
    }

    /** The project file behind [path] in the editor (watched); null in an exported game or for engine defaults. */
    private fun editorFile(path: String, paths: AssetPaths): File? {
        if (paths.projectRoot == null) return null
        return File(paths.absolute(path)).takeIf { it.isFile && it.isAbsolute }
    }

    /** The baked impostor next to the asset ([FoliageImpostors.cachePath]), when it exists; else blank. */
    private fun impostorPath(path: String, file: File?, paths: AssetPaths): String {
        val cached = FoliageImpostors.cachePath(path)
        val exists = if (file != null) FoliageImpostors.cacheFile(file).isFile else paths.readBytes(cached) != null
        return if (exists) cached else ""
    }
}
