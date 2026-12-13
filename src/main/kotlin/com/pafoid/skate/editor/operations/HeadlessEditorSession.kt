package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import java.io.File

/**
 * Opens [project] (a `.skateproject` file or its folder) with the editor's own [ProjectManager], with no window, GL
 * or ImGui: assets stay path references. [console] takes the engine's log output, so a tool can keep its stdout for
 * results.
 */
fun headlessEditorSession(project: File, console: ((String, LogLevel) -> Unit)? = null): EditorSession {
    val file = findProjectFile(project)
    val engine = Engine(referenceOnlyAssets = true)
    console?.let { engine.logger.consoleSink = it }
    val projects = ProjectManager(engine)
    val undoRedo = UndoRedoManager(engine.eventSystem, engine.logger)
    if (!projects.openProjectFile(file)) throw OpFailure(projects.lastError ?: "Could not open ${file.path}")
    return EditorSession(engine, projects, undoRedo)
}

/** [path] itself, or the project file in the folder [path]. */
fun findProjectFile(path: File): File {
    val extensions = FileType.PROJECT_FILE.extensions
    if (path.isDirectory) {
        return path.listFiles { f -> f.isFile && f.extension in extensions }?.minByOrNull { it.name }?.absoluteFile
            ?: throw OpFailure("No .skateproject file found in ${path.path}")
    }
    if (!path.isFile) throw OpFailure("Project not found: ${path.path}")
    return path.absoluteFile
}
