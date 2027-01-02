package com.pafoid.skate.engine.assets.cooked

import com.pafoid.skate.engine.assets.cooked.ImportCacheIndex.Row
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.OutdatedSchemaException
import com.pafoid.skate.engine.assets.serialization.writeAtomically
import com.pafoid.skate.engine.core.JobSystem
import com.pafoid.skate.engine.render.ui.SdfGenerator
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap

/**
 * Cooked imports that survive the session, in the project's `.skate/cache/import/`. An entry holds the bytes the pack
 * holds (`.skmodel`, KTX2, cooked fonts) and is named by a key over the source's bytes, its kind, the import settings
 * that change the cooked bytes and the importer version: never the GUID or the path, so a rename still hits and two
 * copies of one file share an entry.
 *
 * `index.json` ([FileKind.IMPORT_CACHE_INDEX]) only speeds lookups up: per source it keeps the size, mtime and settings
 * hash its key was computed for, so a warm lookup reads no source bytes. A lost, corrupt or outdated index costs one
 * hash per source, never a cook. Entries are derived data: one that fails to read is deleted and cooked again, never
 * upgraded (GameEngine.md rule 8).
 *
 * Thread-safe. Index changes stay in memory until [flush] (also run by [sweep] and after each cook in [getOrCook]).
 * Several processes may use one project's cache: each file is replaced whole, the last index written wins, and a cook
 * that cannot be stored is still returned. Nothing is written for a project whose folder is gone.
 */
class ImportCache(
    val projectRoot: File,
    val maxBytes: Long = DEFAULT_MAX_BYTES,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /**
     * One kind of cooked output. [suffixes] are its entry files (textures have ASTC and ETC2); [version] covers the
     * cooker, the format and any native importer, so changing it misses every entry of the kind.
     */
    data class Kind(val name: String, val suffixes: List<String>, val version: String) {
        init {
            require(name.matches(Regex("[a-z0-9]+"))) { "Kind name must be lowercase alphanumeric: $name" }
            require(suffixes.isNotEmpty())
        }

        val suffix: String get() = suffixes.first()

        companion object {
            /** ASTC then ETC2, as the pack holds them. */
            val TEXTURE = Kind(
                "texture",
                TextureCooker.Format.entries.map { it.suffix },
                "cooker=${TextureCooker.VERSION};ktx2",
            )
            val FONT = Kind(
                "font",
                listOf(".${CookedFontFormat.EXTENSION}"),
                "format=${CookedFontFormat.VERSION};field=${SdfGenerator.VERSION}",
            )
        }
    }

    /**
     * A source file, the import settings that change its cooked bytes, and its GUID (from the `.meta`). The GUID only
     * names the index row, so a moved file keeps its fast path; a source without one is tracked by path.
     */
    data class Source(val file: File, val settings: Map<String, String> = emptyMap(), val guid: AssetId? = null)

    val root: File = File(projectRoot, DIR)
    private val index = ImportCacheIndex(File(root, INDEX_FILE))

    var hits = 0L
        @Synchronized get
        private set
    var misses = 0L
        @Synchronized get
        private set

    /** Where the entry of [key] with [suffix] lives: `<kind>/<key[0..2]>/<key><suffix>`. */
    fun entryFile(kind: Kind, key: String, suffix: String = kind.suffix): File =
        File(root, "${kind.name}/${key.take(2)}/$key$suffix")

    /**
     * The key for [source]. Trusted from the index when its row has the same size, mtime and settings; otherwise the
     * file is hashed and the row updated. Null when the file cannot be read. [trustIndex] false always hashes.
     */
    fun key(kind: Kind, source: Source, trustIndex: Boolean = true): String? {
        val file = source.file
        val path = relativePath(projectRoot, file)
        val rowId = source.guid?.value ?: "path:$path"
        val settings = settingsHash(kind, source.settings)
        val stamp = Row(kind.name, path, file.length(), file.lastModified(), settings, key = "")
        val trusted = if (trustIndex) synchronized(this) { index.trustedKey(rowId, stamp) } else null
        return trusted
            ?: contentKey(kind, file, source.settings)?.also { key ->
                synchronized(this) { index.put(rowId, stamp.copy(key = key)) }
            }
    }

    /** The entry's bytes, or null when absent. Marks it used. */
    fun read(kind: Kind, key: String, suffix: String = kind.suffix): ByteArray? =
        runCatching { Files.readAllBytes(entryFile(kind, key, suffix).toPath()) }.getOrNull()?.also {
            synchronized(this) { index.touch(entryId(kind, key), clock()) }
        }

    /** Atomic: readers see the old entry or the whole new one. */
    fun write(kind: Kind, key: String, bytes: ByteArray, suffix: String = kind.suffix) {
        if (!projectRoot.isDirectory) return
        writeAtomically(entryFile(kind, key, suffix), bytes)
        synchronized(this) { index.touch(entryId(kind, key), clock()) }
    }

    /** Deletes every file of the entry, so the next lookup cooks it again. */
    fun remove(kind: Kind, key: String) {
        kind.suffixes.forEach { entryFile(kind, key, it).delete() }
        synchronized(this) { index.forget(entryId(kind, key)) }
    }

    /**
     * The decoded entry of [source], or [cook]ed, written and decoded on a miss. An entry that [decode] rejects
     * (corrupt, [OutdatedSchemaException], newer version) is a miss: it is deleted and cooked again. Null when the
     * source cannot be read or [cook] returns null; a [decode] failure on freshly cooked bytes is thrown.
     */
    fun <T : Any> getOrCook(
        kind: Kind,
        source: Source,
        suffix: String = kind.suffix,
        decode: (ByteArray) -> T,
        cook: () -> ByteArray?,
    ): T? {
        val key = key(kind, source) ?: return null
        val cached = read(kind, key, suffix)?.let { bytes ->
            runCatching { decode(bytes) }.getOrNull() ?: run { remove(kind, key); null }
        }
        synchronized(this) { if (cached != null) hits++ else misses++ }
        return cached ?: cook()?.let { bytes ->
            decode(bytes).also {
                store(kind, key, mapOf(suffix to bytes))
            }
        }
    }

    /**
     * Every file of [source]'s entry by suffix ([Kind.suffixes]), or [cook]ed and written on a miss. A hit needs every
     * suffix present and accepted by [validate]; otherwise the entry is deleted and cooked again. [cook] must return
     * every suffix of the kind, or null (source unreadable, nothing to cook); nothing is written then.
     */
    fun getOrCookAll(
        kind: Kind,
        source: Source,
        validate: (suffix: String, bytes: ByteArray) -> Unit,
        cook: () -> Map<String, ByteArray>?,
    ): Map<String, ByteArray>? {
        val key = key(kind, source) ?: return null
        val cached = kind.suffixes.mapNotNull { suffix ->
            read(kind, key, suffix)?.takeIf { runCatching { validate(suffix, it) }.isSuccess }?.let { suffix to it }
        }.toMap()
        val complete = cached.size == kind.suffixes.size
        if (!complete && cached.isNotEmpty()) remove(kind, key)
        synchronized(this) { if (complete) hits++ else misses++ }
        return cached.takeIf { complete } ?: cook()?.also { cooked ->
            require(cooked.keys == kind.suffixes.toSet()) { "${kind.name} cooked ${cooked.keys}" }
            store(kind, key, cooked)
        }
    }

    /** Writes the index if it changed since the last flush. Never throws: a failed write is tried again next time. */
    @Synchronized
    fun flush() {
        if (projectRoot.isDirectory) index.flush()
    }

    /** The bytes of every entry file now on disk. */
    val sizeOnDisk: Long get() = entryFiles(root).sumOf { it.length() }

    /**
     * Run after a project opens, on a worker (`sweepAsync`). Deletes orphans (an entry no index row points to, unused
     * for [ORPHAN_AGE_MS]), then, when the cache holds more than [maxBytes], least recently used entries until it holds
     * at most [TRIM_RATIO] of it. Temp files that old, left by a killed process, go too. Returns the bytes deleted.
     * Never overlaps [clear] on the same instance.
     */
    @Synchronized
    fun sweep(maxBytes: Long = this.maxBytes): Long {
        val now = clock()
        val groups = entryFiles(root).groupBy { entryIdOf(it) }.filterNotNullKeys()
        var freed = deleteTempFiles(root, olderThan = now - ORPHAN_AGE_MS)
        val live = index.liveEntryIds()
        val lastUse = groups.mapValues { (id, files) -> index.lastUse(id) ?: files.maxOf { it.lastModified() } }
        val (orphans, kept) = groups.keys.partition { it !in live && now - lastUse.getValue(it) > ORPHAN_AGE_MS }
        orphans.forEach { freed += deleteEntry(index, it, groups.getValue(it)) }
        var total = kept.sumOf { id -> groups.getValue(id).sumOf { it.length() } }
        val target = (maxBytes * TRIM_RATIO).toLong()
        val oldestFirst = kept.sortedBy { lastUse.getValue(it) }.iterator()
        if (total > maxBytes) {
            while (total > target && oldestFirst.hasNext()) {
                val id = oldestFirst.next()
                val bytes = deleteEntry(index, id, groups.getValue(id))
                total -= bytes
                freed += bytes
            }
        }
        flush()
        return freed
    }

    /**
     * Deletes every entry and the index; always safe, the next lookups cook again. Call it on the [shared] instance:
     * another instance does not wait for a running [sweep], whose open index file cannot be deleted on Windows.
     */
    @Synchronized
    fun clear() {
        root.deleteRecursively()
        index.reset()
    }

    companion object {
        const val DIR = ".skate/cache/import"
        const val INDEX_FILE = "index.json"
        const val DEFAULT_MAX_BYTES = 2L * 1024 * 1024 * 1024
        const val TRIM_RATIO = 0.8
        const val ORPHAN_AGE_MS = 7L * 24 * 60 * 60 * 1000

        private const val VERSION_SETTING = "importer.version"
        private const val KIND_SETTING = "importer.kind"

        /**
         * [CookCache.contentKey] with the kind and importer version folded into the hashed settings (its kind prefix
         * is not hashed), as a file-name-safe hex key.
         */
        fun contentKey(kind: Kind, source: File, settings: Map<String, String> = emptyMap()): String? =
            CookCache.contentKey(kind.name, source, settings + importerSettings(kind))?.substringAfter(':')

        private val SHARED = HashMap<File, ImportCache>()
        private val PROJECT_ROOTS = ConcurrentHashMap<File, Optional<File>>()

        /** One instance per project in the process, so its index is not written by two instances. */
        fun shared(projectDir: File): ImportCache =
            projectDir.canonicalFile.let { dir -> synchronized(SHARED) { SHARED.getOrPut(dir) { ImportCache(dir) } } }

        /**
         * The [shared] cache of the project holding [file]: the nearest folder above it with a `.skateproject` file.
         * Null outside a project (an exported game's extracted files, a loose file).
         */
        fun forFile(file: File): ImportCache? = projectRootOf(file.absoluteFile.parentFile)?.let(::shared)

        private fun projectRootOf(dir: File?): File? {
            if (dir == null) return null
            return PROJECT_ROOTS.getOrPut(dir) {
                val isRoot = dir.listFiles { f -> f.isFile && f.name.endsWith(PROJECT_EXTENSION) }.orEmpty().any()
                Optional.ofNullable(if (isRoot) dir else projectRootOf(dir.parentFile))
            }.orElse(null)
        }

        private const val PROJECT_EXTENSION = ".skateproject"

        private fun importerSettings(kind: Kind) = mapOf(KIND_SETTING to kind.name, VERSION_SETTING to kind.version)

        private fun settingsHash(kind: Kind, settings: Map<String, String>): String {
            val digest = MessageDigest.getInstance("SHA-256")
            (settings + importerSettings(kind)).toSortedMap().forEach { (k, v) ->
                digest.update("$k=$v\n".toByteArray(Charsets.UTF_8))
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        private fun entryId(kind: Kind, key: String) = "${kind.name}/$key"
    }
}

/**
 * [ImportCache.sweep] on a [JobSystem] worker, never the calling thread: the editor and the CLI start it after a
 * project opens. [maxBytes] is the budget (the editor passes its setting). The JobSystem logs a
 * failure.
 *
 * To stop it, cancel the job, then call [ImportCache.flush]: that waits for a sweep that runs, and one that has not
 * begun does nothing. Joining the job would also wait for a free worker.
 */
fun ImportCache.sweepAsync(jobs: JobSystem, maxBytes: Long = this.maxBytes): Job = jobs.runIO {
    synchronized(this@sweepAsync) { if (isActive) sweep(maxBytes) }
}

/**
 * Deletes [source]'s entry, found from its content now, so its next lookup cooks it again even when its size and mtime
 * look unchanged. Identical files share the entry. Returns whether there was one.
 */
fun ImportCache.forget(kind: ImportCache.Kind, source: ImportCache.Source): Boolean {
    val key = key(kind, source, trustIndex = false) ?: return false
    val cached = kind.suffixes.any { entryFile(kind, key, it).isFile }
    remove(kind, key)
    flush()
    return cached
}

private fun ImportCache.store(kind: ImportCache.Kind, key: String, files: Map<String, ByteArray>) {
    runCatching { files.forEach { (suffix, bytes) -> write(kind, key, bytes, suffix) } }
    flush()
}

private val ENTRY_KEY = Regex("[0-9a-f]{64}")

private fun deleteTempFiles(root: File, olderThan: Long): Long =
    root.walkTopDown().filter { it.isFile && it.name.endsWith(".tmp") && it.lastModified() < olderThan }.toList()
        .sumOf { file -> file.length().takeIf { file.delete() } ?: 0L }

/** Deletes the entry's files and its last-use record; returns the bytes freed. */
private fun deleteEntry(index: ImportCacheIndex, id: String, files: List<File>): Long {
    index.forget(id)
    return files.sumOf { file -> file.length().takeIf { file.delete() } ?: 0L }
}

/** `<kind>/<key>` of an entry file, or null for anything else. */
private fun entryIdOf(file: File): String? =
    file.name.takeWhile { it != '.' }.takeIf { ENTRY_KEY.matches(it) }
        ?.let { "${file.parentFile.parentFile.name}/$it" }

/** Entry files under `<kind>/<xx>/`: not the index, not a temp file of a write in progress. */
private fun entryFiles(root: File): List<File> =
    root.listFiles { f -> f.isDirectory }.orEmpty().flatMap { kindDir ->
        kindDir.listFiles { f -> f.isDirectory }.orEmpty().flatMap { shard ->
            shard.listFiles { f -> f.isFile && !f.name.endsWith(".tmp") }.orEmpty().asList()
        }
    }

private fun relativePath(projectRoot: File, file: File): String {
    val abs = file.absoluteFile.normalize()
    val base = projectRoot.absoluteFile.normalize()
    return if (abs.startsWith(base)) abs.relativeTo(base).invariantSeparatorsPath else abs.invariantSeparatorsPath
}

@Suppress("UNCHECKED_CAST")
private fun <V> Map<String?, V>.filterNotNullKeys(): Map<String, V> = filterKeys { it != null } as Map<String, V>
