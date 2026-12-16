package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.events.Event
import java.io.File

sealed class ScriptEditorAction(eventName: String) : Event(eventName) {
    /** Opens [file] in a tab; [line] (1-based) scrolls to it, as a click on an error does. */
    data class Open(val file: File, val line: Int? = null) : ScriptEditorAction("script_editor.open")

    /** Writes [text] to [file] as an undoable command; the runtime hot-reloads the changed file. */
    data class Save(val file: File, val text: String) : ScriptEditorAction("script_editor.save")

    /** [file] was written with [text] (the editor marks it saved only then). */
    data class Saved(val file: File, val text: String) : ScriptEditorAction("script_editor.saved")

    data class Create(val directory: File, val input: String) : ScriptEditorAction("script_editor.create")

    data class SetPath(val component: ScriptComponent, val path: String) : ScriptEditorAction("script_editor.set_path")

    data class EditProperties(val component: ScriptComponent, val properties: Map<String, String>) :
        ScriptEditorAction("script_editor.edit_properties")
}
