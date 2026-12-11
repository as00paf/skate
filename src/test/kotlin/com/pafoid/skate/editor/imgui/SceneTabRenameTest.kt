package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.events.EditorEvent
import com.pafoid.skate.editor.gizmos.EditorCamera
import com.pafoid.skate.editor.loading.LoadingRunner
import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.handlers.SceneActionHandler
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabSource
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * The scene tab's Rename asks for a name and renames the scene to it. Before, it sent the current name, which the
 * rename handler ignores.
 */
class SceneTabRenameTest {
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
    private val tabBar = EditorScenesTabBar(events, mockk(relaxed = true))
    private val main = Scene("Main")

    /**
     * The rename and its undo save the scene into the temp project, and the scene manager writes scene files on a background
     * thread: wait for those writes before JUnit deletes the temp folder (a file still being written cannot be
     * deleted on Windows).
     */
    @AfterEach
    fun waitForSceneWrites() {
        sceneManager.flushSaves()
    }

    private fun setUp() {
        val projectManager = mockk<ProjectManager>(relaxed = true).also {
            every { it.getProjectDirectory() } returns projectDir
            // The rename saves under the project path: keep it inside the temp dir.
            every { it.currentProject } returns mockk<Project>(relaxed = true).also { p ->
                every { p.projectPath } returns File(projectDir, "Game.skate").path
            }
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
        sceneManager.openScene(main)
    }

    @Test
    fun tabMenuRename_RenamesTheSceneToTheEnteredName_AndUndoRestoresIt() {
        setUp()

        // What the tab's Rename menu item publishes, then what the prompt's Rename button runs.
        events.publish(EditorEvent.RenameScenePrompt(main))
        assertSame(main, tabBar.renameModal.target, "the prompt opens for the tab's scene")
        assertTrue(tabBar.renameModal.submit("  Level  "))

        assertEquals("Level", main.name)
        assertNull(tabBar.renameModal.target, "answered")
        assertEquals(1, undo.getUndoCount())

        undo.undo()
        assertEquals("Main", main.name)
    }

    @Test
    fun tabMenuRename_WithBlankOrUnchangedName_SendsNothing() {
        setUp()
        events.publish(EditorEvent.RenameScenePrompt(main))

        assertFalse(tabBar.renameModal.submit("   "))
        assertFalse(tabBar.renameModal.submit("Main"))

        assertEquals("Main", main.name)
        assertEquals(0, undo.getUndoCount())
        assertSame(main, tabBar.renameModal.target, "still open for a real name")
    }

    @Test
    fun renameRequest_IsNullForAPrefabStage() {
        val stage = Scene("Crate").also { it.prefabSource = PrefabSource(File(projectDir, "Crate.prefab"), "crate") }

        assertNull(sceneRenameRequest(stage, "Barrel"))
        assertEquals("Level", sceneRenameRequest(main, " Level ")?.newName)
    }
}
