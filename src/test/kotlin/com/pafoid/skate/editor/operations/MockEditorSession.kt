package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import io.mockk.every
import io.mockk.mockk

/** An editor session for handler tests: the real [undo] history and [logger], no engine behind it. */
fun mockEditorSession(
    undo: UndoRedoManager,
    logger: LoggerService = LoggerService(),
    projects: ProjectManager = mockk(relaxed = true),
    audio: AudioEngine? = null,
): EditorSession {
    val engine = mockk<Engine>(relaxed = true)
    every { engine.logger } returns logger
    audio?.let { every { engine.audioEngine } returns it }
    return EditorSession(engine, projects, undo)
}
