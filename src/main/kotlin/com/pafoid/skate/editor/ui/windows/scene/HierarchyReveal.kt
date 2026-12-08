package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene

/** EDT-128: what "Show selected in hierarchy" opens to bring an object's row into view. */
internal object HierarchyReveal {
    /**
     * The nodes to open, outermost first, so [target]'s row is drawn: its ancestors. Null when there is no row to show:
     * nothing selected, an object of another scene, or a runtime-only object (ECS-19, never a row, EDT-94).
     */
    fun ancestorsToOpen(scene: Scene, target: GameObject?): List<GameObject>? {
        if (target == null || target is Scene) return null
        val chain = generateSequence(target) { it.parent }.toList()
        if (chain.last() !== scene) return null
        if (chain.any { it !== scene && it.isRuntimeOnly }) return null
        return target.ancestors().toList().asReversed()
    }

    /** True when the search [filter] hides [target]'s row (its name does not match), so revealing it clears the search. */
    fun hiddenByFilter(target: GameObject, filter: String): Boolean =
        filter.isNotEmpty() && !target.name.contains(filter, ignoreCase = true)
}
