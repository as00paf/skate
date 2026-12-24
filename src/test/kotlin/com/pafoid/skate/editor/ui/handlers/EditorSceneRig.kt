package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.gizmos.EditorCamera
import com.pafoid.skate.editor.loading.LoadingRunner
import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.project.SceneTabs
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.SceneEdits
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.templates.pathEchoAssets
import io.mockk.every
import io.mockk.mockk
import java.io.File

/** Runs loading steps on the calling thread, at once. */
object InlineSteps : StepExecutor {
    override fun background(block: () -> Unit) = block()
    override fun main(block: () -> Unit) = block()
}

/** A relaxed [ProjectManager] whose project directory is [dir]. */
fun projectIn(dir: File?): ProjectManager = mockk<ProjectManager>(relaxed = true).also {
    every { it.getProjectDirectory() } returns dir
}

/**
 * What the editor's scene handlers run on in a test: a real [SceneManager], [EventSystem], [Serializer] and
 * [UndoRedoManager] behind a relaxed [engine]. [isPlaying] answers `Engine.runtimePlaying`.
 */
class EditorSceneRig(private val isPlaying: () -> Boolean = { false }) {
    val events = EventSystem()
    val serializer = Serializer()
    val sceneManager =
        SceneManager(pathEchoAssets(), events, serializer, mockk(relaxed = true), mockk(relaxed = true))
    val engine: Engine = mockk<Engine>(relaxed = true).also {
        every { it.eventSystem } returns events
        every { it.sceneManager } returns sceneManager
        every { it.serializer } returns serializer
        every { it.runtimePlaying } answers { isPlaying() }
        every { it.logger } returns LoggerService()
    }
    val undo = UndoRedoManager(events, LoggerService(), SceneEdits(sceneManager, events))

    /**
     * The editor's [SceneTabs] on [projects], started (EditorViews.scenes), with loading steps run inline. [pick]
     * answers Save As; null keeps the editor's own file dialog. The caller resets EditorViews.
     */
    fun sceneActions(projects: ProjectManager, pick: ((Scene) -> String?)? = null): SceneTabs {
        val editorCamera = mockk<EditorCamera>(relaxed = true).also {
            every { it.camera } returns CameraComponent()
            every { it.transform } returns Transform()
        }
        val loading = LoadingRunner(events, InlineSteps)
        val session = EditorSession(engine, projects, undo)
        val tabs = if (pick == null) {
            SceneTabs(engine, projects, editorCamera, session, loading)
        } else {
            SceneTabs(engine, projects, editorCamera, session, loading, pick)
        }
        return tabs.also { it.start() }
    }
}
