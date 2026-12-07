package com.pafoid.skate.editor.ui.handlers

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
import com.pafoid.skate.engine.ecs.prefab.PrefabSource
import com.pafoid.skate.engine.events.SceneAction
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * EDT-140: a prefab stage (ECS-23) cannot be renamed. The hierarchy's rename button was hidden, but its context menu
 * still renamed the stage, and a rename saves the scene, so the unfinished prefab edits were written to the .prefab.
 */
class PrefabStageRenameTest {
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
    private val undo = UndoRedoManager(events, LoggerService())

    private fun setUp() {
        val projectManager = mockk<ProjectManager>(relaxed = true).also {
            every { it.getProjectDirectory() } returns projectDir
        }
        val editorCamera = mockk<EditorCamera>(relaxed = true).also {
            every { it.camera } returns CameraComponent()
            every { it.transform } returns Transform()
        }
        val inline = object : StepExecutor {
            override fun background(block: () -> Unit) = block()
            override fun main(block: () -> Unit) = block()
        }
        SceneActionHandler(engine, projectManager, undo, editorCamera, LoadingRunner(events, inline))
    }

    @Test
    fun renamingAPrefabStage_IsRefused_AndWritesNothing() {
        setUp()
        val prefabFile = File(projectDir, "Assets/Prefabs/Crate.prefab")
        val stage = Scene("Crate").also { it.prefabSource = PrefabSource(prefabFile, "crate") }
        sceneManager.openScene(stage)

        events.publish(SceneAction.RenameRequested(stage, "Barrel"))

        assertEquals("Crate", stage.name)
        assertFalse(prefabFile.exists(), "the stage was not saved to its .prefab")
        assertEquals(0, undo.getUndoCount())
    }

    @Test
    fun renamingASceneStillWorks() {
        setUp()
        val scene = Scene("Main")
        sceneManager.openScene(scene)

        events.publish(SceneAction.RenameRequested(scene, "Level"))

        assertEquals("Level", scene.name)
        assertEquals(1, undo.getUndoCount())
    }
}
