package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.InputSettingsAction
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.InputSettingsOps
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.engine.core.EventSystem

/** Project Settings › Input: each edit runs its operation (saved to the project at once). */
class InputSettingsActionHandler(eventSystem: EventSystem, private val session: EditorSession) {
    init {
        eventSystem.subscribe<InputSettingsAction.SetDeadZones> { event ->
            if (session.projects.currentProject == null) return@subscribe
            InputSettingsOps.setDeadZones.runInEditor(session, InputSettingsOps.DeadZones(event.after, event.label, event.before))
        }
        eventSystem.subscribe<InputSettingsAction.SetRumbleProfiles> { event ->
            if (session.projects.currentProject == null) return@subscribe
            InputSettingsOps.setRumbleProfiles.runInEditor(session, InputSettingsOps.Rumble(event.after, event.labelKey, event.before))
        }
    }
}
