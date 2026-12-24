package com.pafoid.skate.engine.environment

import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent

/**
 * [OceanRuntime.find] and [OceanRuntime.findTerrain] without a tree walk per call: the candidates (every ocean and
 * terrain under the root, in hierarchy order) are collected again only when the root or [EcsChanges.version] changes.
 * What can change without a structure change (enabled flags, a terrain built later) is checked on each call, over the
 * candidates only, so the answers match the walks.
 */
class OceanSceneLookup {
    private val oceans = ArrayList<OceanComponent>()
    private val terrains = ArrayList<GameObject>()
    private var builtRoot: GameObject? = null
    private var builtVersion = -1L

    /** Tree walks done; one per root or structure change. */
    var walks = 0
        private set

    /** As [OceanRuntime.find]. */
    fun ocean(root: GameObject): OceanComponent? {
        sync(root)
        for (ocean in oceans) if (ocean.enabled) return ocean
        return null
    }

    /** As [OceanRuntime.findTerrain]. */
    fun terrain(root: GameObject): GameObject? {
        sync(root)
        var best: GameObject? = null
        var bestSize = 0f
        for (go in terrains) {
            val size = go.getComponent<TerrainComponent>()?.takeIf { it.enabled }?.runtime?.layout?.size ?: continue
            if (size > bestSize) { best = go; bestSize = size }
        }
        return best
    }

    private fun sync(root: GameObject) {
        val version = EcsChanges.version
        if (root === builtRoot && version == builtVersion) return
        oceans.clear()
        terrains.clear()
        collect(root)
        builtRoot = root
        builtVersion = version
        walks++
    }

    /** Only the first component of each type counts, as in getComponent. */
    private fun collect(go: GameObject) {
        go.getComponent<OceanComponent>()?.let { oceans += it }
        if (go.getComponent<TerrainComponent>() != null && go.getComponent<Transform>() != null) terrains += go
        for (child in go.children) collect(child)
    }
}
