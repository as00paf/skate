package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.events.Event
import java.io.File

sealed class ScriptEditorAction(eventName: String) : Event(eventName) {
    /** Opens [file] in the Script Editor window. */
    data class Open(val file: File) : ScriptEditorAction("script_editor.open")

    /** Writes [text] to [file] as an undoable command; the runtime hot-reloads the changed file. */
    data class Save(val file: File, val text: String) : ScriptEditorAction("script_editor.save")

    /** [file] was written with [text] (EDT-10: the editor marks it saved only then). */
    data class Saved(val file: File, val text: String) : ScriptEditorAction("script_editor.saved")

    /** Creates a script from the template in [directory] and opens it. */
    data class Create(val directory: File, val input: String) : ScriptEditorAction("script_editor.create")

    /** Points [component] at the script file [path] as one undoable command (EDT-123). */
    data class SetPath(val component: ScriptComponent, val path: String) : ScriptEditorAction("script_editor.set_path")

    /** Sets [component]'s parameter values to [properties] as one undoable command (SCR-08). */
    data class EditProperties(val component: ScriptComponent, val properties: Map<String, String>) :
        ScriptEditorAction("script_editor.edit_properties")
}
