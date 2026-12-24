package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.PlayControls
import com.pafoid.skate.editor.ui.actions.PlayRequest
import com.pafoid.skate.engine.ui.PauseMenuActions

object EditorPauseActions {
    fun install(actions: PauseMenuActions, play: () -> PlayControls = { EditorViews.play }) {
        actions.restart = {
            play().request(PlayRequest.Reset)
            play().request(PlayRequest.Play)
        }
        actions.quit = { play().request(PlayRequest.Stop) }
    }
}
