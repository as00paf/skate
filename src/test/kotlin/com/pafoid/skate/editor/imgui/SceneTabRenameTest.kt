package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.ui.handlers.EditorSceneRig
import com.pafoid.skate.editor.ui.handlers.projectIn
import com.pafoid.skate.editor.events.EditorEvent
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.ecs.Scene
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

class SceneTabRenameTest {
    @TempDir
    lateinit var projectDir: File

    private val rig = EditorSceneRig()
    private val events = rig.events
    private val sceneManager = rig.sceneManager
    private val undo = rig.undo
    private val tabBar = EditorScenesTabBar(events, mockk(relaxed = true))
    private val main = Scene("Main")

    @AfterEach
    fun waitForSceneWrites() {
        sceneManager.flushSaves()
    }

    private fun setUp() {
        val projectManager = mockk<ProjectManager>(relaxed = true).also {
            every { it.getProjectDirectory() } returns projectDir
            every { it.currentProject } returns mockk<Project>(relaxed = true).also { p ->
                every { p.projectPath } returns File(projectDir, "Game.skate").path
            }
        }
        rig.sceneActions(projectManager)
        sceneManager.openScene(main)
    }

    @Test
    fun tabMenuRename_RenamesTheSceneToTheEnteredName_AndUndoRestoresIt() {
        setUp()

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
