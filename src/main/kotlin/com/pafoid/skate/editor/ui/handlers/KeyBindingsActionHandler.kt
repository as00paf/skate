package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.KeyBindingsAction
import com.pafoid.skate.editor.input.BindingProfileStore
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.InputSettingsOps
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputMappings
import com.pafoid.skate.engine.input.ProjectActions
import java.io.File

class KeyBindingsActionHandler(
    eventSystem: EventSystem,
    private val session: EditorSession,
    private val projectActions: () -> ProjectActions? = { null },
    private val actionMap: () -> ActionMap?,
) {
    init {
        eventSystem.subscribe<KeyBindingsAction.Apply> { event ->
            val input = target() ?: return@subscribe
            InputSettingsOps.editBindings.runInEditor(session, InputSettingsOps.BindingEdit(event.operation, input))
        }
        eventSystem.subscribe<KeyBindingsAction.EditProjectActions> { event ->
            val input = target()?.takeIf { it.projectActions != null } ?: return@subscribe
            val edit = InputSettingsOps.ProjectActionsEdit(event.after, event.labelKey, event.labelArgs, input)
            InputSettingsOps.editProjectActions.runInEditor(session, edit)
        }
        eventSystem.subscribe<KeyBindingsAction.SaveProfile> { event ->
            val map = actionMap() ?: return@subscribe
            store()?.save(map.toProfile(event.name))
        }
        eventSystem.subscribe<KeyBindingsAction.DeleteProfile> { event -> store()?.delete(event.name) }
    }

    /** The live map the window edits, with the project's actions; null without a project. */
    private fun target(): InputSettingsOps.InputTarget? {
        if (mappings() == null) return null
        return InputSettingsOps.InputTarget(actionMap() ?: return null, projectActions())
    }

    private fun mappings(): InputMappings? = session.projects.currentProject?.gameplaySettings?.inputMappings

    private fun store(): BindingProfileStore? =
        session.projects.getProjectDirectory()?.let { BindingProfileStore(File(it, BindingProfileStore.DIRECTORY)) }
}
