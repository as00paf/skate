package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene

/**
 * Highlighted when the object or an ancestor below the [Scene] is selected or hovered, so a mesh-less physics root (the
 * skateboard) highlights its visual children. Selection takes precedence over hover. Nothing while the scene runs, like
 * the grid.
 */
object SelectionHighlight {
    const val NONE = 0.0f
    const val SELECTED = 1.0f
    const val HOVERED = 2.0f

    fun stateOf(go: GameObject, scene: Scene): Float {
        if (scene.isRunning) return NONE
        val hovered = scene.hoveredGameObject
        var isHovered = false
        for (node in sequenceOf(go) + go.ancestors()) {
            if (scene.isSelected(node)) return SELECTED
            if (node === hovered) isHovered = true
        }
        return if (isHovered) HOVERED else NONE
    }
}
