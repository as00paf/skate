package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.AudioAction
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.operations.AudioOps
import com.pafoid.skate.editor.operations.ComponentEdit
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpTargets.runInEditorSession
import com.pafoid.skate.editor.operations.Ref
import com.pafoid.skate.engine.core.EventSystem

/** The Audio Source and Reverb Zone inspectors and the mixer: each edit runs its audio operation. */
class AudioActionHandler(eventSystem: EventSystem, session: EditorSession) {
    init {
        eventSystem.subscribe<ProjectEvent.Opened> { event ->
            session.engine.audioEngine.applyConfig(event.project.gameplaySettings.audio.toConfig())
        }
        eventSystem.subscribe<AudioAction.EditReverbZone> { event ->
            AudioOps.editReverbZone.runInEditorSession(session, ComponentEdit(Ref.live(event.zone)) { _, _ -> event.settings })
        }
        eventSystem.subscribe<AudioAction.EditComponent> { event ->
            AudioOps.editComponent.runInEditorSession(session, ComponentEdit(Ref.live(event.component)) { _, _ -> event.settings })
        }
        eventSystem.subscribe<AudioAction.EditBuses> { event ->
            if (session.projects.currentProject == null) return@subscribe
            AudioOps.editBuses.runInEditorSession(session, event.settings)
        }
    }
}
