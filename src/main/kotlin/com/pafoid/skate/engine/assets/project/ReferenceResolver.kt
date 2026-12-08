package com.pafoid.skate.engine.assets.project

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.pack.PackedGuids
import java.io.File

/**
 * Turns asset references into paths [AssetPaths] can read (AST-65): a GUID through the pack's GUID table (exported
 * game), the project's `.meta` sidecars (editor) or an engine default's derived GUID; anything else (a path, an
 * `engine:` reference) stays as it is. Read-only: unlike `AssetRegistry.scan`, it never writes a sidecar. The editor
 * index is built on the first GUID and rebuilt once per unknown GUID, so a file created since is found.
 */
class ReferenceResolver(private val paths: AssetPaths) {
    private val table by lazy { PackedGuids.read(paths) }
    private var index: Map<String, String>? = null
    private val misses = HashSet<String>()

    /** The path of [reference], or null for a GUID nothing knows. */
    @Synchronized
    fun resolve(reference: String): String? {
        val id = AssetId.parseOrNull(reference) ?: return reference
        val root = paths.projectRoot ?: return PackedGuids.resolve(table, reference)
        EngineDefaults.referenceOf(id)?.let { return it }
        index(root, refresh = false)[id.value]?.let { return it }
        if (!misses.add(id.value)) return null
        return index(root, refresh = true)[id.value]
    }

    private fun index(root: File, refresh: Boolean): Map<String, String> {
        if (!refresh) index?.let { return it }
        val found = HashMap<String, String>()
        root.walkTopDown()
            .onEnter { it == root || (!it.name.startsWith(".") && it.name != "builds" && it.name != "Builds") }
            .filter { it.isFile && AssetMeta.isSidecar(it) }
            .forEach { sidecar ->
                val asset = File(sidecar.parentFile, sidecar.name.removeSuffix(".${AssetMeta.EXTENSION}"))
                val guid = runCatching { AssetMeta.read(asset)?.guid?.value }.getOrNull() ?: return@forEach
                found.putIfAbsent(guid, asset.relativeTo(root).invariantSeparatorsPath)
            }
        index = found
        return found
    }
}
