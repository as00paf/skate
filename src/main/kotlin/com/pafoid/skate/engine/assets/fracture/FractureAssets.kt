package com.pafoid.skate.engine.assets.fracture

import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.loading.AssetReloader
import com.pafoid.skate.engine.assets.pack.PackedGuids
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import com.pafoid.skate.engine.physics3d.destruction.FractureFormat
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Where `.skfracture` assets (PHY-29 §6.1) are read from, by reference (a GUID, or a path). [file] is the file on disk
 * in the editor (watched for hot reload); null in an exported game, which reads from the pack.
 */
interface FractureAssetSource {
    fun read(reference: String): ByteArray?
    fun file(reference: String): File? = null

    companion object {
        val NONE = object : FractureAssetSource {
            override fun read(reference: String): ByteArray? = null
        }

        /** The editor: references resolve through the project's [registry] to files under its root. */
        fun forRegistry(registry: AssetRegistry): FractureAssetSource = object : FractureAssetSource {
            override fun file(reference: String): File? {
                val path = registry.resolve(reference) ?: run {
                    registry.scan() // a fracture file created since the last scan
                    registry.resolve(reference)
                }
                return path?.let { File(registry.root, it) }?.takeIf { it.isFile }
            }

            override fun read(reference: String): ByteArray? = file(reference)?.readBytes()
        }

        /** An exported game: GUIDs resolve through the pack's GUID table, the file is the pack entry. */
        fun forPack(paths: AssetPaths): FractureAssetSource = object : FractureAssetSource {
            private val table by lazy { PackedGuids.read(paths) }
            override fun read(reference: String): ByteArray? = PackedGuids.resolve(table, reference)?.let(paths::readBytes)
        }
    }
}

/**
 * Process-wide `.skfracture` access (AST-61, PHY-29 slice 29b), like `TerrainAssets`: the host sets [source] (the
 * editor from the open project's registry, an exported game from its pack). Each asset is decoded once with
 * [FractureFormat] and cached, failures included, until it changes; [version] grows on every change so users rebuild.
 *
 * Hot reload: [poll] checks the files of the assets used so far (editor only); a changed file, once stable for two
 * polls, is dropped from the cache and read again on the next [get].
 */
object FractureAssets {
    @Volatile
    var source: FractureAssetSource = FractureAssetSource.NONE
        set(value) {
            field = value
            clear()
        }

    /** Milliseconds between hot-reload checks. */
    var pollIntervalMs: Long = 500
    var clock: () -> Long = System::currentTimeMillis

    private val cache = ConcurrentHashMap<String, Result<FractureData>>()
    private val versions = ConcurrentHashMap<String, Long>()
    private val reloader = AssetReloader()
    private var lastPoll = Long.MIN_VALUE

    /** The fracture data of [reference], or null (blank or unknown reference, missing, malformed or newer file). */
    fun get(reference: String): FractureData? = load(reference)?.getOrNull()

    /** Why [reference] cannot be loaded, or null when it loads (or is blank). */
    fun failure(reference: String): String? =
        load(reference)?.exceptionOrNull()?.let { it.message ?: it::class.simpleName.orEmpty() }

    private fun load(reference: String): Result<FractureData>? {
        if (reference.isBlank()) return null
        return cache.getOrPut(reference) {
            source.file(reference)?.let { file -> synchronized(reloader) { reloader.watch(reference, file) { invalidate(reference) } } }
            runCatching {
                val bytes = source.read(reference) ?: error("no .${FractureData.EXTENSION} for $reference")
                FractureFormat.decode(bytes.toString(Charsets.UTF_8))
            }
        }
    }

    fun version(reference: String): Long = versions[reference] ?: 0L

    /** Forgets [reference] so the next [get] reads it again, and bumps its [version]. */
    fun invalidate(reference: String) {
        cache.remove(reference)
        versions.merge(reference, 1L, Long::plus)
    }

    fun clear() {
        cache.clear()
        synchronized(reloader) { reloader.watchedKeys.toList().forEach(reloader::unwatch) }
        versions.replaceAll { _, v -> v + 1 }
    }

    /** Checks the watched files for changes (editor hot reload); returns the references invalidated. */
    fun poll(): List<String> {
        val now = clock()
        if (lastPoll != Long.MIN_VALUE && now - lastPoll < pollIntervalMs) return emptyList()
        lastPoll = now
        return synchronized(reloader) { reloader.poll() }
    }
}
