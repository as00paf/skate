package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.ui.actions.PlayControls
import com.pafoid.skate.editor.ui.actions.PlayRequest
import com.pafoid.skate.engine.ui.PauseMenuActions
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EditorPauseActionsTest {
    private val requests = mutableListOf<PlayRequest>()
    private val play = object : PlayControls {
        override val mode = PlayMode.PLAYING
        override val canReset = true
        override fun request(request: PlayRequest) {
            requests += request
        }
    }
    private val actions = PauseMenuActions().also { EditorPauseActions.install(it) { play } }

    @Test
    fun Restart_ResetsToThePrePlaySnapshotAndKeepsPlaying() {
        actions.restart()
        assertEquals(listOf(PlayRequest.Reset, PlayRequest.Play), requests)
    }

    @Test
    fun Quit_Stops() {
        actions.quit()
        assertEquals(listOf<PlayRequest>(PlayRequest.Stop), requests)
    }
}
