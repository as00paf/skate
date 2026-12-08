package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.environment.WaterQueries
import com.pafoid.skate.engine.getComponent

/**
 * Whether the listener is under water (AUD-22, GPL-29 §7.1), by the underwater view's test (`UnderwaterView`), over
 * [WaterQueries]' volumes: a bounded water when inside its rectangle, below its moving surface and above its floor;
 * the ocean when below its moving surface where it is sea (not land, not under a bounded water that cuts it), at any
 * depth.
 */
class UnderwaterProbe {
    private val waters = WaterQueries()
    private val found = ArrayList<GameObject>()

    /** True when ([x], [y], [z]) is under a water surface of the scene under [root] at time [t]. */
    fun isUnderwater(root: GameObject, x: Float, y: Float, z: Float, t: Float, environment: EnvironmentComponent?): Boolean {
        found.clear()
        collect(root)
        // The ocean comes last; its runtime is shared with the renderer and physics, so refreshing it is cheap
        waters.refresh(found, environment, root)
        found.clear()
        for (volume in waters.volumes) {
            if (!volume.containsXZ(x, z)) continue
            val surface = volume.surfaceY(x, z, t)
            when (volume) {
                // A bounded water is under its surface down to its floor; a bounded water that cuts the ocean is
                // outside the ocean's containsXZ, so there only that water counts
                is WaterQueries.Bounded -> if (y < surface && y > volume.bottomY) return true
                // The ocean has no floor for the listener, as for the underwater view: below the surface is under
                is WaterQueries.Ocean -> if (!surface.isNaN() && y < surface) return true
            }
        }
        return false
    }

    private fun collect(go: GameObject) {
        if (go.getComponent<WaterComponent>() != null) found += go
        for (child in go.children) collect(child)
    }
}
