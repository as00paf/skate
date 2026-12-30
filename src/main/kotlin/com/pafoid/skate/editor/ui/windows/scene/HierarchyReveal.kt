package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.automation.UiItem
import com.pafoid.skate.editor.automation.UiNode
import com.pafoid.skate.editor.automation.UiPath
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

    fun rowsNamedBy(path: UiPath, scene: Scene, window: List<UiNode>): List<Pair<GameObject, UiItem>> {
        val rows = scene.persistentChildren.filter { it.isTopLevel }.flatMap { rowsUnder(it, window) }
        val part = UiNode.of(path.segments.last())
        val rowOfItsPart = path.parent()
        return rows.filter { (_, row) -> path.matches(row) }.ifEmpty {
            rows.filter { (_, row) -> rowOfItsPart?.matches(row) == true }
                .map { (obj, row) -> obj to row.copy(scope = row.scope + row.node, node = part) }
        }
    }

    private fun rowsUnder(obj: GameObject, scope: List<UiNode>): List<Pair<GameObject, UiItem>> {
        val node = UiNode.of(null, obj.name)
        val id = obj.uId.toFloat()
        val row = UiItem(scope, node, id, id, id, id, visible = false, closed = true)
        return listOf(obj to row) + obj.persistentChildren.flatMap { rowsUnder(it, scope + node) }
    }

    fun hiddenByFilter(target: GameObject, filter: String): Boolean =
        filter.isNotEmpty() && !target.name.contains(filter, ignoreCase = true)
}
