package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.environment.OceanRuntime
import com.pafoid.skate.engine.environment.WaterQueries
import com.pafoid.skate.engine.getComponent

/**
 * Whether the listener is under water (AUD-22, GPL-29 §7.1), by the underwater view's test (`UnderwaterView`):
 * bounded waters first, through [WaterQueries]: under one when inside its rectangle, below its moving surface and above
 * its floor; a bounded water that cuts the ocean hides it there. Then the ocean: below its moving surface where its
 * mask says sea.
 */
class UnderwaterProbe {
    private val waters = WaterQueries()
    private val found = ArrayList<GameObject>()

    /** True when ([x], [y], [z]) is under a water surface of the scene under [root] at time [t]. */
    fun isUnderwater(root: GameObject, x: Float, y: Float, z: Float, t: Float, environment: EnvironmentComponent?): Boolean {
        found.clear()
        collect(root)
        waters.refresh(found, environment)
        found.clear()
        var oceanCut = false
        for (volume in waters.volumes) {
            if (!volume.containsXZ(x, z)) continue
            if (y < volume.surfaceY(x, z, t) && y > volume.floorY) return true
            if (volume.water.cutsOcean) oceanCut = true
        }
        if (oceanCut) return false
        val ocean = OceanRuntime.find(root) ?: return false
        val runtime = ocean.runtime
        // Shared with the renderer and physics: cheap when nothing changed
        runtime.refresh(ocean, OceanRuntime.findTerrain(root), environment)
        if (y > ocean.seaLevel + runtime.waves.totalAmplitude) return false
        val surface = runtime.surfaceY(x, z, t)
        return !surface.isNaN() && y < surface
    }

    private fun collect(go: GameObject) {
        if (go.getComponent<WaterComponent>() != null) found += go
        for (child in go.children) collect(child)
    }
}
