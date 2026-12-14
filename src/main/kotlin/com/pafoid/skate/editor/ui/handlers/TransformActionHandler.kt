package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.objects.TransformCommand
import com.pafoid.skate.editor.events.TransformAction
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.EntityOps
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.engine.core.EventSystem

/** Inspector and gizmo transform edits, recorded through the entity.transform and entity.setUiRect operations. */
class TransformActionHandler(eventSystem: EventSystem, session: EditorSession) {
    private val sceneManager = session.engine.sceneManager

    init {
        eventSystem.subscribe<TransformAction.Edited> { event ->
            // Execute re-applies the new state (a no-op after an inspector edit) and records it.
            transform(session, listOf(event.entry) + event.mirrors)
        }
        eventSystem.subscribe<TransformAction.Dragged> { event ->
            transform(session, event.entries)
        }
        eventSystem.subscribe<TransformAction.UiRectEdited> { event ->
            val scene = sceneManager.currentScene ?: return@subscribe
            val args = EntityOps.UiRect(EntityOps.Targets.of(scene, listOf(event.gameObject)), element = event.element, before = event.before, after = event.after)
            if (EntityOps.setUiRect.runInEditor(session, args) is OpResult.Ok) scene.isDirty = true
        }
    }

    private fun transform(session: EditorSession, entries: List<TransformCommand.Entry>) {
        if (EntityOps.transform.runInEditor(session, EntityOps.TransformEdit(entries = entries)) is OpResult.Ok) {
            sceneManager.currentScene?.isDirty = true
        }
    }
}
