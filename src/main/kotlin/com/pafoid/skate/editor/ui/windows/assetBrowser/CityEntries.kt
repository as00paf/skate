package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.assetimport.osm.CityGenerator
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import java.io.File

class CityEntries(private val backend: () -> PhysicsBackend?) {
    private data class Seen(val stamp: Long, val backend: PhysicsBackend, val outdated: Boolean)

    private val seen = HashMap<String, Seen>()

    /** By name only: no file access per drawn tile. */
    fun isCity(file: File): Boolean = file.name.endsWith(CityGenerator.SNAPSHOT_SUFFIX)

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
