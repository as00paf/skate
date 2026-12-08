package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.assetimport.osm.CityGenerator
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import java.io.File

/**
 * Generated cities in the Asset Browser (AST-17 §8, EDT-153): a city's saved OSM data, `Assets/Data/<city>.osm.json`,
 * is its entry. It opens in the City dialog and regenerates from the menu, and is badged when it was built for another
 * kind of colliders than the project's physics [backend] needs (null without a project).
 *
 * Whether a city is outdated comes from its `.meta`; it is read again only when the sidecar or the backend changes, so
 * drawing the tab every frame does not read files.
 */
class CityEntries(private val backend: () -> PhysicsBackend?) {
    private data class Seen(val stamp: Long, val backend: PhysicsBackend, val outdated: Boolean)

    private val seen = HashMap<String, Seen>()

    /** By name only: no file access per drawn tile. */
    fun isCity(file: File): Boolean = file.name.endsWith(CityGenerator.SNAPSHOT_SUFFIX)

    /** The city's name as its files are named (`<city>.osm.json` → `<city>`). */
    fun cityName(file: File): String = file.name.removeSuffix(CityGenerator.SNAPSHOT_SUFFIX)

    fun isOutdated(file: File): Boolean {
        if (!isCity(file)) return false
        val physics = backend() ?: return false
        val stamp = AssetMeta.sidecarOf(file).lastModified()
        val known = seen[file.path]
        if (known != null && known.stamp == stamp && known.backend == physics) return known.outdated
        return CityGenerator.isOutdated(file, physics).also { seen[file.path] = Seen(stamp, physics, it) }
    }
}
