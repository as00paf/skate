package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.ecs.Scene

/**
 * The edit-mode undo history while Play runs: Play sets it aside, so Play's own steps start on an empty
 * stack; Stop puts it back in their place, pointed at the restored copies of its objects. [onDropped] hears how many
 * steps could not follow their objects.
 */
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

    /**
     * Play starts on [scenes] (the open scenes, in tab order). [restoredScenes] gives, in the same order, the scene now
     * in each place after a restore, or null when its tab was closed.
     */
    fun setAside(scenes: List<Scene>, restoredScenes: () -> List<Scene?>) {
        // A Play that ended without Stop left its edit history aside: it goes back under that Play's steps first.
        putBack()
        val positions = undo.sceneEdits?.let { edits -> scenes.map(edits::bookmark) }.orEmpty()
        aside = Aside(undo.takeHistory(), PrePlayObjects(scenes), restoredScenes, positions)
    }

    /** Stop or Reset replaced the scenes: Play's own steps reference the replaced objects and go. */
    fun scenesRestored() {
        undo.clear()
        aside?.restored = true
    }

    /** Play ended: the edit history replaces Play's steps (or goes under them when nothing was restored). */
    fun putBack() {
        val set = aside ?: return
        aside = null
        if (!set.restored) {
            // The objects are still the pre-Play ones, and Play's steps follow the edit steps.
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

    /** The project closes or the editor quits: the history set aside goes with it. */
    fun drop() {
        aside = null
    }
}
