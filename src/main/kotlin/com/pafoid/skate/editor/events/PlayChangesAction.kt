package com.pafoid.skate.editor.events

import com.pafoid.skate.editor.systems.playchanges.PlayChange
import com.pafoid.skate.engine.events.Event

/** The Play Changes dialog's requests, run by PlayChangesActionHandler. */
sealed class PlayChangesAction(eventName: String) : Event(eventName) {
    /** Writes [changes] into the edit scene as one undo step. */
    data class Keep(val changes: List<PlayChange>) : PlayChangesAction("play_changes.keep")
}
