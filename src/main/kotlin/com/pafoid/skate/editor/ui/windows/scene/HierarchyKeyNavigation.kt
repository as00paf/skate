package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.engine.ecs.GameObject

/** Keyboard navigation of the Scene hierarchy tree (EDT-127), kept apart from ImGui so it can be tested. */
object HierarchyKeyNavigation {
    enum class Key { UP, DOWN, PAGE_UP, PAGE_DOWN, HOME, END, LEFT, RIGHT }

    /** What a key does: select [select], and/or open ([open] true) or close ([open] false) [toggle]. */
    data class Step(val select: GameObject? = null, val toggle: GameObject? = null, val open: Boolean = false)

    /**
     * [rows] are the visible rows in draw order, [current] the selected row (null = nothing selected yet),
     * [isOpen] whether a row's children are shown, [pageSize] how many rows a page holds.
     */
    fun step(key: Key, rows: List<GameObject>, current: GameObject?, isOpen: (GameObject) -> Boolean, pageSize: Int): Step {
        if (rows.isEmpty()) return Step()
        val index = rows.indexOf(current)
        val page = pageSize.coerceAtLeast(1)
        fun at(i: Int) = Step(select = rows[i.coerceIn(0, rows.lastIndex)])
        return when (key) {
            Key.HOME -> at(0)
            Key.END -> at(rows.lastIndex)
            Key.UP -> if (index < 0) at(rows.lastIndex) else at(index - 1)
            Key.DOWN -> if (index < 0) at(0) else at(index + 1)
            Key.PAGE_UP -> if (index < 0) at(0) else at(index - page)
            Key.PAGE_DOWN -> if (index < 0) at(0) else at(index + page)
            Key.LEFT -> when {
                current == null || index < 0 -> Step()
                current.persistentChildren.isNotEmpty() && isOpen(current) -> Step(toggle = current, open = false)
                else -> Step(select = current.parent?.takeIf { it in rows })
            }
            Key.RIGHT -> when {
                current == null || index < 0 || current.persistentChildren.isEmpty() -> Step()
                !isOpen(current) -> Step(toggle = current, open = true)
                else -> Step(select = rows.getOrNull(index + 1)?.takeIf { it.parent === current })
            }
        }
    }

    /**
     * How to scroll a row spanning [itemTop]..[itemBottom] into a view spanning [viewTop]..[viewBottom]: null when it
     * is fully visible (no jump), 0 to align it with the top when it is above, 1 to align it with the bottom when below.
     */
    fun scrollAlign(itemTop: Float, itemBottom: Float, viewTop: Float, viewBottom: Float): Float? = when {
        itemTop < viewTop -> 0f
        itemBottom > viewBottom -> 1f
        else -> null
    }
}
