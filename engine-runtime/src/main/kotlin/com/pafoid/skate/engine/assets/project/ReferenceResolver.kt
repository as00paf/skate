package com.pafoid.skate.engine.assets.project

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.pack.PackedGuids
import java.io.File

/**
 * Read-only: unlike `AssetRegistry.scan`, never writes a sidecar. The editor index is rebuilt once per unknown GUID, so
 * a file created since is found, and whenever the indexed file is gone, so a renamed or moved one is found. A deleted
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
        val cached = index(root, refresh = false)[id.value]
        if (cached != null && File(root, cached).exists()) return cached
        val restored = deleted[id.value]?.let { File(root, it).exists() } == true
        if (cached == null && !misses.add(id.value) && !restored) return null
        val found = index(root, refresh = true)[id.value]
        if (restored) deleted.remove(id.value)
        if (found == null && cached != null) {
            deleted[id.value] = cached
            misses += id.value
        }
        return found
    }

    /** Searches the project once for all the GUIDs that [resolve] did not find. */
    @Synchronized
    fun retryMisses() {
        val root = paths.projectRoot ?: return
        if (misses.isEmpty()) return
        val found = index(root, refresh = true)
        misses.removeAll(found.keys)
        deleted.keys.removeAll(found.keys)
    }

    private fun index(root: File, refresh: Boolean): Map<String, String> {
        if (!refresh) index?.let { return it }
        val found = HashMap<String, String>()
        root.walkTopDown()
            .onEnter { it == root || (!it.name.startsWith(".") && it.name != "builds" && it.name != "Builds") }
            .filter { it.isFile && AssetMeta.isSidecar(it) }
            .forEach { sidecar ->
                val asset = File(sidecar.parentFile, sidecar.name.removeSuffix(".${AssetMeta.EXTENSION}"))
                if (!asset.exists()) return@forEach
                val guid = runCatching { AssetMeta.read(asset)?.guid?.value }.getOrNull() ?: return@forEach
                found.putIfAbsent(guid, asset.relativeTo(root).invariantSeparatorsPath)
            }
        index = found
        return found
    }
}
