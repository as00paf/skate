package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.WaterAction
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.LookOps
import com.pafoid.skate.editor.operations.runFromEditor
import com.pafoid.skate.engine.core.EventSystem

class WaterActionHandler(
    eventSystem: EventSystem,
    private val session: EditorSession,
) {
    init {
        eventSystem.subscribe<WaterAction.EditWaves> { event ->
            LookOps.editWaterWaves.runFromEditor(
                session,
                LookOps.Waves(water = event.water, before = event.before, after = event.after, scene = session.engine.sceneManager.currentScene),
            )
        }
    }
}
