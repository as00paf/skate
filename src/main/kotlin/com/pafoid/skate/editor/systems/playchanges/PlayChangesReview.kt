package com.pafoid.skate.editor.systems.playchanges

class PlayChangesReview {
    var rows: List<PlayChange> = emptyList()
        private set

    val isEmpty: Boolean get() = rows.isEmpty()

    fun show(changes: List<PlayChange>) {
        rows = changes
    }

    fun take(row: PlayChange): PlayChange? {
        if (rows.none { it === row }) return null
        rows = rows.filterNot { it === row }
        return row
    }

    fun takeAll(): List<PlayChange> = rows.also { rows = emptyList() }

    fun clear() {
        rows = emptyList()
    }
}
