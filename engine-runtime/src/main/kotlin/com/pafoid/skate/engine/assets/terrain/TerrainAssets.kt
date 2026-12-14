package com.pafoid.skate.engine.assets.terrain

import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.loading.AssetReloader
import com.pafoid.skate.engine.assets.pack.PackedGuids
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.terrain.TerrainChunkBuilder
import com.pafoid.skate.engine.terrain.TerrainRuntime
import java.io.File
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/** [folder] is the writable folder in the editor (watched for hot reload); null in an exported game, which reads the pack. */
interface TerrainAssetSource {
    fun read(reference: String, relativePath: String): ByteArray?
    fun folder(reference: String): File? = null

    /** Reads without the rest of the file. Null when the source cannot (the default) or the range is outside it: fall back to [read]. */
    fun readRange(reference: String, relativePath: String, offset: Int, length: Int): ByteArray? = null

    companion object {
        val NONE = object : TerrainAssetSource {
            override fun read(reference: String, relativePath: String): ByteArray? = null
        }

        fun forRegistry(registry: AssetRegistry): TerrainAssetSource = object : TerrainAssetSource {
            @Volatile private var scanned = false

            override fun folder(reference: String): File? {
                val path = registry.resolve(reference) ?: if (!scanned) {
                    scanned = true // once, on the first unknown GUID: a new terrain registers itself on create
                    registry.scan()
                    registry.resolve(reference)
                } else null
                return path?.let { File(registry.root, it) }?.takeIf { it.isDirectory }
            }

            override fun read(reference: String, relativePath: String): ByteArray? =
                folder(reference)?.let { File(it, relativePath) }?.takeIf { it.isFile }?.readBytes()
        }

        fun forPack(paths: AssetPaths): TerrainAssetSource = object : TerrainAssetSource {
            private val table by lazy { PackedGuids.read(paths) }
            override fun read(reference: String, relativePath: String): ByteArray? {
                val folder = PackedGuids.resolve(table, reference) ?: return null
                return paths.readBytes("${folder.trimEnd('/')}/$relativePath")
            }

            override fun readRange(reference: String, relativePath: String, offset: Int, length: Int): ByteArray? {
                val folder = PackedGuids.resolve(table, reference) ?: return null
                return paths.readPackedRange("${folder.trimEnd('/')}/$relativePath", offset, length)
            }
        }
    }
}

/**
 * Process-wide `.skterrain` access, cached until [invalidate]; an asset's [version] grows on every change so terrains
 * reapply it. Hot reload waits until a change is stable for two polls, so half-written files are skipped.
 */
object TerrainAssets {
    @Volatile
    var source: TerrainAssetSource = TerrainAssetSource.NONE
        set(value) {
            field = value
            clear()
        }

    var pollIntervalMs: Long = 500
    var clock: () -> Long = System::currentTimeMillis

    private val documents = ConcurrentHashMap<String, Result<TerrainDocument>>()
    private val regions = ConcurrentHashMap<String, Result<ByteArray?>>()
    private val headers = ConcurrentHashMap<String, Result<TerrainRegionFile.Header?>>()
    private val versions = ConcurrentHashMap<String, Long>()
    private val watched = ConcurrentHashMap<String, Watch>()
    private val applied = WeakHashMap<TerrainRuntime, Pair<String, Long>>()
    private var lastPoll = Long.MIN_VALUE

    private class Watch(var stamp: Map<String, Pair<Long, Long>>, var pending: Map<String, Pair<Long, Long>>? = null)

    fun version(reference: String): Long = versions[reference] ?: 0L

    /** Null for an unknown GUID or a missing or unreadable `terrain.json`. */
    fun document(reference: String): TerrainDocument? {
        watch(reference)
        return documents.getOrPut(reference) {
            runCatching {
                val bytes = source.read(reference, TerrainAssetStore.DOCUMENT) ?: error("no ${TerrainAssetStore.DOCUMENT}")
                TerrainDocument.decode(bytes.toString(Charsets.UTF_8))
            }
        }.getOrNull()
    }

    /** Safe from worker threads. With ranged reads (the pack) only the region header and the chunk's record are read. */
    fun chunk(reference: String, cx: Int, cz: Int, chunkQuads: Int, sampleSpacing: Float): TerrainRegionFile.ChunkRecord? {
        val path = TerrainAssetStore.regionPath(cx, cz)
        val key = "$reference|$path"
        val header = headers.getOrPut(key) { runCatching { readHeader(reference, path) } }.getOrNull()
        if (header != null) {
            return runCatching {
                if (header.chunkQuads != chunkQuads || header.sampleSpacing != sampleSpacing) return null
                val slot = TerrainRegionFile.slotOf(cx, cz)
                val entry = header.entries[slot]
                if (!entry.present) return null
                val stored = source.readRange(reference, path, entry.offset, entry.storedSize) ?: return null
                val raw = TerrainRegionFile.unpackRecord(header, slot, stored)
                TerrainRegionFile.decodeChunk(TerrainRegionFile.Record(raw, entry.flags), chunkQuads)
            }.getOrNull()
        }
        val bytes = regions.getOrPut(key) { runCatching { source.read(reference, path) } }.getOrNull() ?: return null
        return runCatching { TerrainAssetStore.chunkFrom(bytes, cx, cz, chunkQuads, sampleSpacing) }.getOrNull()
    }

    private fun readHeader(reference: String, path: String): TerrainRegionFile.Header? =
        source.readRange(reference, path, 0, TerrainRegionFile.HEADER_BYTES)?.let(TerrainRegionFile::readHeader)

    /** Bumps its version. */
    fun invalidate(reference: String) {
        documents.remove(reference)
        regions.keys.removeIf { it.startsWith("$reference|") }
        headers.keys.removeIf { it.startsWith("$reference|") }
        versions.merge(reference, 1L, Long::plus)
    }

    fun clear() {
        documents.clear(); regions.clear(); headers.clear(); watched.clear()
        synchronized(applied) { applied.clear() }
        versions.replaceAll { _, v -> v + 1 }
    }

    /** Refreshes the cache so the saved state is not reloaded over it. Null when the asset has no writable folder. */
    fun save(terrain: TerrainComponent): TerrainSaveResult? {
        val ref = terrain.asset.takeIf { it.isNotBlank() } ?: return null
        val folder = source.folder(ref) ?: return null
        val result = TerrainAssetStore(folder).save(terrain)
        documents.remove(ref)
        regions.keys.removeIf { it.startsWith("$ref|") }
        headers.keys.removeIf { it.startsWith("$ref|") }
        watched[ref]?.let { it.stamp = stamp(folder); it.pending = null }
        // The runtime already holds what was saved: mark it applied at the current version.
        synchronized(applied) { applied[terrain.runtime] = ref to version(ref) }
        return result
    }

    /** Copies a new document version into the component so its key reflects it. */
    fun beforeBuild(terrain: TerrainComponent) {
        val ref = terrain.asset.takeIf { it.isNotBlank() } ?: return
        val v = version(ref)
        val last = synchronized(applied) { applied[terrain.runtime] }
        if (last != null && last.first == ref && last.second == v) return
        document(ref)?.applyTo(terrain)
    }

    /** Chunks without a record keep the generated heights, or stay flat for `DATA` without data. Returns the chunks loaded. */
    fun afterBuild(terrain: TerrainComponent, rebuilt: Boolean): Int {
        val ref = terrain.asset.takeIf { it.isNotBlank() } ?: return 0
        val runtime = terrain.runtime
        val v = version(ref)
        val last = synchronized(applied) { applied[runtime] }
        if (!rebuilt && last != null && last.first == ref && last.second == v) return 0
        val layout = runtime.layout ?: return 0
        val generator = runtime.generator
        var loaded = 0
        for (chunk in runtime.chunks) {
            val record = chunk(ref, chunk.cx, chunk.cz, layout.chunkQuads, layout.spacing)
            val changed = when {
                record != null && record.heights.size == chunk.heights.size -> {
                    record.heights.copyInto(chunk.heights)
                    chunk.paintedBiomeIds = record.paintedBiomeIds
                    loaded++
                    true
                }
                // A record removed since the last load: back to the generated heights, nothing painted.
                !rebuilt && last != null && generator != null -> {
                    TerrainChunkBuilder.build(generator, chunk.cx, chunk.cz).heights.copyInto(chunk.heights)
                    chunk.paintedBiomeIds = null
                    true
                }
                else -> false
            }
            if (changed) {
                generator?.let { TerrainChunkBuilder.refreshDerived(it, chunk) }
                chunk.dirty = true
            }
        }
        runtime.markEdited()
        synchronized(applied) { applied[runtime] = ref to v }
        return loaded
    }

    fun poll(): List<String> {
        val now = clock()
        if (!AssetReloader.isPollDue(lastPoll, now, pollIntervalMs)) return emptyList()
        lastPoll = now
        val changed = ArrayList<String>()
        for ((ref, w) in watched) {
            val folder = source.folder(ref) ?: continue
            val current = stamp(folder)
            when {
                current == w.stamp -> w.pending = null
                w.pending == current -> { w.stamp = current; w.pending = null; invalidate(ref); changed += ref }
                else -> w.pending = current
            }
        }
        return changed
    }

    /** For tests and the editor regaining focus. */
    fun pollNow(): List<String> {
        lastPoll = Long.MIN_VALUE
        return poll()
    }

    private fun watch(reference: String) {
        if (watched.containsKey(reference)) return
        val folder = source.folder(reference) ?: return
        watched[reference] = Watch(stamp(folder))
    }

    private fun stamp(folder: File): Map<String, Pair<Long, Long>> {
        val files = listOf(File(folder, TerrainAssetStore.DOCUMENT)) +
            File(folder, TerrainAssetStore.REGIONS_DIR).listFiles { f -> f.isFile && f.name.endsWith(".bin") }.orEmpty()
        return files.filter { it.isFile }.associate { it.name to (it.lastModified() to it.length()) }
    }
}
