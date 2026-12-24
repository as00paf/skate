package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.operations.AssetOps.projectFile
import com.pafoid.skate.engine.assets.cooked.ImportCache
import com.pafoid.skate.engine.utils.AssetsPacker
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.File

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
            val projectDir = projectDir(session)
            val root = File(projectDir, ImportCache.DIR)
            val usage = CacheUsage.of(root)
            return OpResult.Ok(buildJsonObject {
                put("path", root.absolutePath)
                put("exists", root.isDirectory)
                put("entries", usage.entries)
                put("bytes", usage.bytes)
                put("maxBytes", session.projects.importCacheBudget())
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
            val projectDir = projectDir(session)
            val root = File(projectDir, ImportCache.DIR)
            val usage = CacheUsage.of(root)
            ImportCache.shared(projectDir).clear()
            AssetsPacker.forgetCookedTextures()
            if (root.exists()) throw OpFailure("Could not delete ${root.absolutePath}: a file is in use")
            return OpResult.Ok(buildJsonObject {
                put("path", root.absolutePath)
                put("deletedEntries", usage.entries)
                put("deletedBytes", usage.bytes)
            })
        }
    }

    data class Reimport(val path: String)

    val reimport = object : Operation<Reimport>(
        "asset.reimport",
        "Imports a model, texture or font again from its source file: deletes its import cache entry, so the next " +
            "use or export cooks it again, and reloads it where it is loaded. Changes no project file; " +
            "cannot be undone",
        OpKind.FILE,
        listOf(
            OpParam("path", OpParamType.PATH, required = true, doc = "The asset's file, relative to the project"),
        ),
    ) {
        override fun parse(args: OpArgs) = Reimport(args.string("path"))

        override fun run(session: EditorSession, args: Reimport): OpResult {
            val file = session.projectFile(args.path)
            if (!file.isFile) throw OpFailure("File not found: ${args.path}")
            val import = CookedImport.of(file)
                ?: throw OpFailure("${file.name} is not a model, texture or font: there is nothing to import again")
            val deleted = import.forget(projectDir(session), file)
            import.reload(session.engine.assetsManager, file)
            return OpResult.Ok(buildJsonObject {
                put("kind", import.name.lowercase())
                put("cacheEntryDeleted", deleted)
            })
        }
    }

    private fun projectDir(session: EditorSession): File =
        session.projects.getProjectDirectory() ?: throw OpFailure("No project is open")

    val all: List<Operation<*>> = listOf(stats, clear, reimport)
}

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
