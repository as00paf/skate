package com.pafoid.skate.engine.assets.project

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.pack.PackedGuids
import java.io.File

/**
 * Read-only: unlike `AssetRegistry.scan`, never writes a sidecar. In the editor the project is searched again for an
 * unknown GUID, so a file created since is found, and when the file found before is gone, so a renamed or moved one is
 * found. A search reads every sidecar of the project: look up the GUIDs of a whole file with [find] first. A deleted
 * file is found again once it is back at its path.
 */
class ReferenceResolver(private val paths: AssetPaths) {
    private val table by lazy { PackedGuids.read(paths) }
    private var index: Map<String, String>? = null
    private val misses = HashSet<String>()
    private val deleted = HashMap<String, String>()

    /** Null for a GUID nothing knows. */
    @Synchronized
    fun resolve(reference: String): String? {
        val id = AssetId.parseOrNull(reference) ?: return reference
        val root = paths.projectRoot ?: return PackedGuids.resolve(table, reference)
        EngineDefaults.referenceOf(id)?.let { return it }
        located(root, id.value)?.let { return it }
        if (needsSearch(root, id.value)) search(root, listOf(id.value))
        return located(root, id.value)
    }

    /**
     * Searches the project at most once for all of [references], so that [resolve] does not search for each. With
     * [retryMisses] the search also covers every GUID that was not found before.
     */
    @Synchronized
    fun find(references: Collection<String>, retryMisses: Boolean = false) {
        val root = paths.projectRoot ?: return
        val unknown = references.mapNotNull(AssetId::parseOrNull)
            .filter { EngineDefaults.referenceOf(it) == null }
            .map { it.value }
            .filter { located(root, it) == null }
        val retry = retryMisses && misses.isNotEmpty()
        if (retry || unknown.any { needsSearch(root, it) }) search(root, unknown)
    }

    private fun located(root: File, guid: String): String? = index?.get(guid)?.takeIf { File(root, it).exists() }

    private fun needsSearch(root: File, guid: String): Boolean =
        guid !in misses || deleted[guid]?.let { File(root, it).exists() } == true

    private fun search(root: File, guids: Collection<String>) {
        val before = index.orEmpty()
        val found = readSidecars(root)
        index = found
        misses.removeAll(found.keys)
        deleted.keys.removeAll(found.keys)
        deleted.values.removeIf { File(root, it).exists() }
        guids.filter { it !in found }.forEach { guid ->
            misses += guid
            before[guid]?.let { deleted[guid] = it }
        }
    }

    private fun readSidecars(root: File): Map<String, String> {
        val found = HashMap<String, String>()
        root.walkTopDown()
            .onEnter { it == root || (!it.name.startsWith(".") && it.name != "builds" && it.name != "Builds") }
            .filter { it.isFile && AssetMeta.isSidecar(it) }
            .forEach { sidecar ->
                val asset = File(sidecar.parentFile, sidecar.name.removeSuffix(".${AssetMeta.EXTENSION}"))
                if (!asset.exists()) return@forEach
                val guid = runCatching { paths.readSidecar(asset)?.guid?.value }.getOrNull() ?: return@forEach
                found.putIfAbsent(guid, asset.relativeTo(root).invariantSeparatorsPath)
            }
        return found
    }
}
