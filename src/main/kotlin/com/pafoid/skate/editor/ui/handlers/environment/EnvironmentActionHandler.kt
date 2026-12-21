package com.pafoid.skate.editor.ui.handlers.environment

import com.pafoid.skate.editor.events.environment.EnvironmentAction
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.LookOps
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.engine.core.EventSystem

class EnvironmentActionHandler(
    private val session: EditorSession,
    private val eventSystem: EventSystem,
) {
    init {
        eventSystem.subscribe<EnvironmentAction.ApplyPresetRequested> {
            LookOps.applyEnvironmentPreset.runInEditor(session, LookOps.WeatherPreset(it.preset, target = it.environment))
        }
    }
}
