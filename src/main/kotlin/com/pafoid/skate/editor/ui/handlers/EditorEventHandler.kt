package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.EditorEvent
import com.pafoid.skate.editor.events.ViewportAction
import com.pafoid.skate.editor.events.WindowAction
import com.pafoid.skate.editor.imgui.ViewportFullScreen
import com.pafoid.skate.engine.core.EventSystem

class EditorEventHandler(
    private val eventSystem: EventSystem,
    private val fullScreen: ViewportFullScreen,
) {
    fun init() {
        // EDT-89: F12 full screen is view state; toggling it adds no Undo entry.
        eventSystem.subscribe<ViewportAction.ToggleFullScreen> { fullScreen.toggle() }

        eventSystem.subscribe<EditorEvent.OpenSearch> {
            eventSystem.publish(WindowAction.Show("window.search"))
        }
    }
}
