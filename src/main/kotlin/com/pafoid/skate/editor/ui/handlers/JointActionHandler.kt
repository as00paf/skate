package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.JointAction
import com.pafoid.skate.editor.operations.ComponentEdit
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpTargets.runInEditorSession
import com.pafoid.skate.editor.operations.PhysicsOps
import com.pafoid.skate.editor.operations.Ref
import com.pafoid.skate.engine.core.EventSystem

class JointActionHandler(eventSystem: EventSystem, session: EditorSession) {
    init {
        eventSystem.subscribe<JointAction.Edit> { event ->
            PhysicsOps.editJoint.runInEditorSession(session, ComponentEdit(Ref.live(event.joint)) { _, _ -> event.settings })
        }
    }
}
