package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.events.ScriptEditorAction
import com.pafoid.skate.editor.events.WindowAction
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.OpTargets.runInEditorSession
import com.pafoid.skate.editor.operations.Ref
import com.pafoid.skate.editor.operations.ScriptOps
import com.pafoid.skate.editor.scripting.ScriptTemplates
import com.pafoid.skate.engine.core.EventSystem
import java.io.File

/** The script editor and the Script inspector: saves and edits run their script operations. */
class ScriptEditorActionHandler(
    private val eventSystem: EventSystem,
    private val session: EditorSession,
) {
    private val logger get() = session.engine.logger

    init {
        eventSystem.subscribe<ScriptEditorAction.Save> { event ->
            if (save(event.file, event.text)) eventSystem.publish(ScriptEditorAction.Saved(event.file, event.text))
        }
        eventSystem.subscribe<ScriptEditorAction.Create> { event -> create(event.directory, event.input) }
        eventSystem.subscribe<ScriptEditorAction.EditProperties> { event ->
            ScriptOps.editProperties.runInEditorSession(session, ScriptOps.Properties(Ref.live(event.component), event.properties))
        }
        eventSystem.subscribe<ScriptEditorAction.SetPath> { event ->
            ScriptOps.setPath.runInEditorSession(session, ScriptOps.SetPath(Ref.live(event.component), event.path))
        }
    }

    private fun save(file: File, text: String): Boolean =
        ScriptOps.save.runInEditorSession(session, ScriptOps.Save(Ref.live(file), text)) is OpResult.Ok

    private fun create(directory: File, input: String) {
        val name = ScriptTemplates.fileName(input) ?: run {
            logger.logEditor("Invalid script name: $input")
            eventSystem.publish(EditorError("error.create_script.title", input, "error.create_script.invalid_name"))
            return
        }
        val file = File(directory, name)
        if (file.exists()) {
            logger.logEditor("Script already exists: ${file.name}")
            eventSystem.publish(EditorError("error.create_script.title", file.absolutePath, "error.create_script.exists"))
            return
        }
        if (!save(file, ScriptTemplates.template())) return
        eventSystem.publish(ScriptEditorAction.Open(file))
        eventSystem.publish(WindowAction.Show(WINDOW))
    }

    companion object {
        const val WINDOW = "window.script_editor"
    }
}
