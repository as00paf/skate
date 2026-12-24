package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.ecs.Scene

class PlayEditHistory(private val undo: UndoRedoManager, private val onDropped: (Int) -> Unit = {}) {
    private class Aside(
        val history: UndoRedoManager.History,
        val objects: PrePlayObjects,
        val restoredScenes: () -> List<Scene?>,
        val positions: List<SceneBookmark>,
    ) {
        var restored = false
    }

    private var aside: Aside? = null

    fun setAside(scenes: List<Scene>, restoredScenes: () -> List<Scene?>) {
        putBack()
        val positions = undo.sceneEdits?.let { edits -> scenes.map(edits::bookmark) }.orEmpty()
        aside = Aside(undo.takeHistory(), PrePlayObjects(scenes), restoredScenes, positions)
    }

    fun scenesRestored() {
        undo.clear()
        aside?.restored = true
    }

    fun putBack() {
        val set = aside ?: return
        aside = null
        if (!set.restored) {
            val play = undo.takeHistory()
            undo.restoreHistory(UndoRedoManager.History(set.history.undo + play.undo, play.redo))
            return
        }
        val restored = set.restoredScenes()
        val (kept, dropped) = PlayHistoryRebinder(set.objects.mapping(restored)).rebind(set.history)
        undo.restoreHistory(kept)
        set.positions.zip(restored).forEach { (position, scene) ->
            if (scene != null) undo.sceneEdits?.restore(position, scene)
        }
        if (dropped > 0) onDropped(dropped)
    }

    fun drop() {
        aside = null
    }
}
