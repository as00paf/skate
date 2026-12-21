package com.pafoid.skate.editor.ui.windows.debug

import java.util.Collections
import java.util.IdentityHashMap

class ConsoleSelection<T : Any> {
    private val selected: MutableSet<T> = Collections.newSetFromMap(IdentityHashMap())

    var anchor: Int = -1
        private set

    var dragging: Boolean = false
        private set

    private var dragBase: Set<T> = emptySet()

    val isEmpty: Boolean get() = selected.isEmpty()

    val size: Int get() = selected.size

    operator fun contains(row: T): Boolean = row in selected

    fun press(rows: List<T>, index: Int, ctrl: Boolean = false, shift: Boolean = false) {
        if (index !in rows.indices) return
        val row = rows[index]
        when {
            shift && anchor in rows.indices -> {
                if (!ctrl) selected.clear()
                selectRange(rows, anchor, index)
            }
            ctrl -> {
                if (!selected.remove(row)) selected.add(row)
                anchor = index
            }
            else -> {
                selected.clear()
                selected.add(row)
                anchor = index
            }
        }
        dragging = true
        dragBase = if (ctrl) selected.toSet() - row else emptySet()
    }

    fun dragTo(rows: List<T>, index: Int) {
        if (!dragging || index !in rows.indices || anchor !in rows.indices) return
        selected.clear()
        selected.addAll(dragBase)
        selectRange(rows, anchor, index)
    }

    fun release() {
        dragging = false
        dragBase = emptySet()
    }

    fun contextPress(rows: List<T>, index: Int) {
        if (index !in rows.indices || rows[index] in selected) return
        selected.clear()
        selected.add(rows[index])
        anchor = index
    }

    fun selectAll(rows: List<T>) {
        selected.clear()
        selected.addAll(rows)
        anchor = if (rows.isEmpty()) -1 else 0
    }

    fun clear() {
        selected.clear()
        anchor = -1
        release()
    }

    fun copyText(rows: List<T>, format: (T) -> String): String? {
        val lines = rows.filter { it in selected }
        return if (lines.isEmpty()) null else lines.joinToString("") { format(it) + "\n" }
    }

    private fun selectRange(rows: List<T>, from: Int, to: Int) {
        for (i in minOf(from, to)..maxOf(from, to)) selected.add(rows[i])
    }
}
