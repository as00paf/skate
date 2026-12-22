package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.gizmos.EditorCamera
import com.pafoid.skate.editor.loading.LoadingRunner
import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.systems.CloseGuard
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager

class EditorActionHandler(
    engine: Engine,
    undoRedoManager: UndoRedoManager,
    projectManager: ProjectManager,
    stringManager: StringManager,
    settingsManager: EditorSettingsManager,
    editorCamera: EditorCamera,
    closeGuard: CloseGuard? = null,
    session: EditorSession,
) {
    private val loading = LoadingRunner(engine.eventSystem, StepExecutor.Jobs(engine.jobSystem))
    val sceneActionHandler = SceneActionHandler(engine, projectManager, undoRedoManager, editorCamera, loading, session)

    @Suppress("unused")
    private val subscribers: List<Any> = listOf(
        ProjectActionHandler(engine, projectManager, settingsManager, undoRedoManager, stringManager, loading, closeGuard, session),
        PlayChangesActionHandler(engine.eventSystem, undoRedoManager),
        ComponentFieldActionHandler(engine.eventSystem, session),
    )
}
