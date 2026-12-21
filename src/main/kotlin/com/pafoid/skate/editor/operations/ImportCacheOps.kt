package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.cooked.ImportCache
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.File

/**
 * The project's import cache, `.skate/cache/import`: the CLI's `skate cache stats|clear`.
 * Hit counts live in the [ImportCache] of the session that cooks, so a fresh session has none to report.
 */
object ImportCacheOps {
    val stats = object : Operation<Unit>(
        "cache.stats",
        "Reports the project's import cache (.skate/cache/import): its path, entries and bytes, per kind, " +
            "and its size budget",
        OpKind.QUERY,
        emptyList(),
    ) {
        override fun parse(args: OpArgs) = Unit

        override fun run(session: EditorSession, args: Unit): OpResult {
            val cache = ImportCache(projectDir(session))
            val usage = CacheUsage.of(cache.root)
            return OpResult.Ok(buildJsonObject {
                put("path", cache.root.absolutePath)
                put("exists", cache.root.isDirectory)
                put("entries", usage.entries)
                put("bytes", usage.bytes)
                put("maxBytes", cache.maxBytes)
                putJsonObject("kinds") {
                    usage.kinds.toSortedMap().forEach { (kind, k) ->
                        putJsonObject(kind) {
                            put("entries", k.entries)
                            put("bytes", k.bytes)
                        }
                    }
                }
            })
        }
    }

    val clear = object : Operation<Unit>(
        "cache.clear",
        "Deletes the project's import cache (.skate/cache/import): every cooked entry and its index; always safe, " +
            "the next imports cook again. Cannot be undone, not even with --dry-run",
        OpKind.FILE,
        emptyList(),
    ) {
        override fun parse(args: OpArgs) = Unit

        override fun run(session: EditorSession, args: Unit): OpResult {
            val cache = ImportCache(projectDir(session))
            val usage = CacheUsage.of(cache.root)
            cache.clear()
            if (cache.root.exists()) throw OpFailure("Could not delete ${cache.root.absolutePath}: a file is in use")
            return OpResult.Ok(buildJsonObject {
                put("path", cache.root.absolutePath)
                put("deletedEntries", usage.entries)
                put("deletedBytes", usage.bytes)
            })
        }
    }

    private fun projectDir(session: EditorSession): File =
        session.projects.getProjectDirectory() ?: throw OpFailure("No project is open")

    val all: List<Operation<*>> = listOf(stats, clear)
}

/**
 * What the cache holds on disk, from its layout `<kind>/<key[0..2]>/<key><suffix>`: an entry is one key of one kind,
 * whatever its suffixes (a texture has ASTC and ETC2). The index and the temp files of a write in progress are not
 * entries.
 */
internal class CacheUsage(val kinds: Map<String, Kind>) {
    class Kind(val entries: Int, val bytes: Long)

    val entries: Int get() = kinds.values.sumOf { it.entries }
    val bytes: Long get() = kinds.values.sumOf { it.bytes }

    companion object {
        private val ENTRY_KEY = Regex("[0-9a-f]{64}")

        fun of(root: File): CacheUsage {
            val kinds = root.listFiles { f -> f.isDirectory }.orEmpty().associate { kindDir ->
                val files = kindDir.listFiles { f -> f.isDirectory }.orEmpty().flatMap { shard ->
                    shard.listFiles { f -> f.isFile && isEntry(f.name) }.orEmpty().asList()
                }
                val keys = files.map { it.name.substringBefore('.') }.toSet()
                kindDir.name to Kind(keys.size, files.sumOf { it.length() })
            }
            return CacheUsage(kinds.filterValues { it.entries > 0 })
        }

        private fun isEntry(name: String) = ENTRY_KEY.matches(name.substringBefore('.')) && !name.endsWith(".tmp")
    }
}
