package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.gizmos.EditorCamera
import com.pafoid.skate.editor.loading.LoadingRunner
import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** ECS-25: a scene file written in the background that cannot be written still opens the "could not save" dialog. */
class SceneSaveFailedDialogTest {
    @TempDir
    lateinit var projectDir: File

    private val events = EventSystem()
    private val serializer = Serializer()
    private val sceneManager = SceneManager(mockk(relaxed = true), events, serializer, mockk(relaxed = true), mockk(relaxed = true))
    private val engine = mockk<Engine>(relaxed = true).also {
        every { it.eventSystem } returns events
        every { it.sceneManager } returns sceneManager
        every { it.serializer } returns serializer
        every { it.runtimePlaying } returns false
        every { it.logger } returns LoggerService()
    }

    @Test
    fun FailedBackgroundWrite_ShowsTheSaveSceneError() {
        val projectManager = mockk<ProjectManager>(relaxed = true).also { every { it.getProjectDirectory() } returns projectDir }
        val editorCamera = mockk<EditorCamera>(relaxed = true).also {
            every { it.camera } returns CameraComponent()
            every { it.transform } returns Transform()
        }
        val inline = object : StepExecutor {
            override fun background(block: () -> Unit) = block()
            override fun main(block: () -> Unit) = block()
        }
        SceneActionHandler(engine, projectManager, UndoRedoManager(events, LoggerService()), editorCamera, LoadingRunner(events, inline))
        val shown = mutableListOf<EditorError>()
        events.subscribe<EditorError> { shown += it }
        val notAFolder = File(projectDir, "Scenes").also { it.writeText("a file where the folder should be") }
        val scene = Scene("Main").also { it.isDirty = true }

        assertTrue(sceneManager.saveScene(scene, notAFolder.path))
        sceneManager.flushSaves()

        assertEquals("error.save_scene.title", shown.single().titleKey)
        assertTrue(shown.single().detail!!.contains("Main.scene"), shown.single().detail)
        assertTrue(scene.isDirty)
    }
}
