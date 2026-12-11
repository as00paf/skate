package com.pafoid.skate.editor.vcs

class ChangeSelection {
    private val selected = linkedSetOf<String>()
    private var known = emptySet<String>()

    /**
     * While a merge is in progress, Git commits every merged file whatever is ticked, so every committable file reads
     * as ticked and the ticks cannot change.
     */
    var locked = false

    fun sync(entries: List<ChangeEntry>) {
        val paths = entries.map { it.path }.toSet()
        entries.filter { it.path !in known && it.change.kind != ChangeKind.CONFLICTING }.forEach { selected += it.path }
        selected.retainAll(paths)
        known = paths
    }

    fun isSelected(path: String): Boolean = locked || path in selected

    fun toggle(path: String) {
        if (locked) return
        if (!selected.remove(path)) selected += path
    }

    /** True when every committable entry is ticked (and there is at least one). */
    fun allSelected(entries: List<ChangeEntry>): Boolean =
        committable(entries).let { list -> list.isNotEmpty() && list.all { isSelected(it.path) } }

    fun toggleAll(entries: List<ChangeEntry>) {
        if (locked) return
        if (allSelected(entries)) selected.clear() else committable(entries).forEach { selected += it.path }
    }

    /** The paths to commit or discard: the ticked entries with their `.meta` files. */
    fun paths(entries: List<ChangeEntry>): List<String> =
        VcsStatusModel.pathsFor(entries, if (locked) committable(entries).map { it.path }.toSet() else selected)

    private fun committable(entries: List<ChangeEntry>) = entries.filter { it.change.kind != ChangeKind.CONFLICTING }
}
