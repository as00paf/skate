package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.CompositeCommand
import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.editor.operations.ComponentOps
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.engine.core.EventSystem

class ComponentFieldActionHandler(eventSystem: EventSystem, session: EditorSession) {
    init {
        eventSystem.subscribe<ComponentFieldAction.Set> { event ->
            ComponentOps.set.runInEditor(session, ComponentOps.SetValue(event.component, event.field, event.value))
        }
        eventSystem.subscribe<ComponentFieldAction.Edited> { event ->
            if (event.mirrors.isEmpty()) {
                ComponentOps.set.runInEditor(session, ComponentOps.EditFields(event.component, event.changes))
                return@subscribe
            }
            // The primary edit plus its copies on the other selected objects, as one undo step.
            val steps = (listOf(event.component to event.changes) + event.mirrors).map { (c, changes) -> { ComponentOps.editStep(c, changes) } }
            session.undoRedo.executeCommand(CompositeCommand("command.CompositeCommand.edit", "Edit", steps))
        }
        eventSystem.subscribe<ComponentFieldAction.Reset> { event ->
            ComponentOps.reset.runInEditor(session, ComponentOps.LiveComponent(event.component))
        }
    }
}
