package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene

internal object HierarchyReveal {
    fun ancestorsToOpen(scene: Scene, target: GameObject?): List<GameObject>? {
        if (target == null || target is Scene) return null
        val chain = generateSequence(target) { it.parent }.toList()
        if (chain.last() !== scene) return null
        if (chain.any { it !== scene && it.isRuntimeOnly }) return null
        return target.ancestors().toList().asReversed()
    }

    fun hiddenByFilter(target: GameObject, filter: String): Boolean =
        filter.isNotEmpty() && !target.name.contains(filter, ignoreCase = true)
}
