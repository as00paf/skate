package com.pafoid.skate.engine.assets.fracture

import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.loading.AssetReloader
import com.pafoid.skate.engine.assets.pack.PackedGuids
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import com.pafoid.skate.engine.physics3d.destruction.FractureFormat
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** [file] is the file on disk in the editor (watched); null in an exported game, which reads from the pack. */
interface FractureAssetSource {
    fun read(reference: String): ByteArray?
    fun file(reference: String): File? = null

    companion object {
        val NONE = object : FractureAssetSource {
            override fun read(reference: String): ByteArray? = null
        }

        fun forRegistry(registry: AssetRegistry): FractureAssetSource = object : FractureAssetSource {
            override fun file(reference: String): File? {
                val path = registry.resolve(reference) ?: run {
                    registry.scan() // a fracture file may have been created since the last scan
                    registry.resolve(reference)
                }
                return path?.let { File(registry.root, it) }?.takeIf { it.isFile }
            }

            override fun read(reference: String): ByteArray? = file(reference)?.readBytes()
        }

        fun forPack(paths: AssetPaths): FractureAssetSource = object : FractureAssetSource {
            private val table by lazy { PackedGuids.read(paths) }
            override fun read(reference: String): ByteArray? = PackedGuids.resolve(table, reference)?.let(paths::readBytes)
        }
    }
}

/**
 * Process-wide `.skfracture` access. Each asset is decoded once and cached, failures included, until it changes;
 * [version] grows on every change. Hot reload drops a changed file once it is stable for two polls.
 */
object FractureAssets {
    @Volatile
    var source: FractureAssetSource = FractureAssetSource.NONE
        set(value) {
            field = value
            clear()
        }

    var pollIntervalMs: Long = 500
    var clock: () -> Long = System::currentTimeMillis

    private val cache = ConcurrentHashMap<String, Result<FractureData>>()
    private val versions = ConcurrentHashMap<String, Long>()
    private val reloader = AssetReloader()
    private var lastPoll = Long.MIN_VALUE

    fun get(reference: String): FractureData? = load(reference)?.getOrNull()

    /** Null when it loads or is blank. */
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

    /** Bumps its [version]. */
    fun invalidate(reference: String) {
        cache.remove(reference)
        versions.merge(reference, 1L, Long::plus)
    }

    fun clear() {
        cache.clear()
        synchronized(reloader) { reloader.watchedKeys.toList().forEach(reloader::unwatch) }
        versions.replaceAll { _, v -> v + 1 }
    }

    fun poll(): List<String> {
        val now = clock()
        if (!AssetReloader.isPollDue(lastPoll, now, pollIntervalMs)) return emptyList()
        lastPoll = now
        return synchronized(reloader) { reloader.poll() }
    }
}
