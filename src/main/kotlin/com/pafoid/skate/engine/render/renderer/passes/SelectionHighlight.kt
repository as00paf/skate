package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene

/**
 * Selection state of a drawn object. An object is highlighted when it or any ancestor below the [Scene] is selected
 * or hovered, so a physics root without a mesh of its own (the skateboard) highlights its visual children. When a
 * child is selected directly, only that child's subtree is. Selection takes precedence over hover. Nothing is
 * highlighted while the scene runs (play mode / exported game), matching the grid, which the debug pass also hides
 * then. Meshes are outlined by [SelectionOutlinePass] (REN-58); terrain chunks are tinted (`SELECTED` uniform).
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
