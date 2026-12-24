package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.handlers.EditorSceneRig
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.prefab.PrefabSource
import com.pafoid.skate.engine.project.Project
import imgui.ImGui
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
    private val sceneManager = rig.sceneManager
    private val undo = rig.undo
    private val tabBar = EditorScenesTabBar(mockk(relaxed = true))
    private val main = Scene("Main")

    @AfterEach
    fun waitForSceneWrites() {
        sceneManager.flushSaves()
        EditorViews.reset()
    }

    private fun setUp() {
        val projectManager = mockk<ProjectManager>(relaxed = true).also {
            every { it.getProjectDirectory() } returns projectDir
            every { it.assetRegistry() } returns null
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

        EditorViews.sceneRename.prompt(main)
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
        EditorViews.sceneRename.prompt(main)

        assertFalse(tabBar.renameModal.submit("   "))
        assertFalse(tabBar.renameModal.submit("Main"))

        assertEquals("Main", main.name)
        assertEquals(0, undo.getUndoCount())
        assertSame(main, tabBar.renameModal.target, "still open for a real name")
    }

    @Test
    fun aTypedName_ActivatesTheRenameButton_AndTheClickRenames() {
        setUp()
        val modal = RenameSceneModal(keyStrings(mutableListOf()))
        ImGuiTestHarness.use {
            UiProbe.active = true
            try {
                val io = ImGui.getIO()
                fun frame() {
                    ImGuiTestHarness.frame(modal::render)
                    UiProbe.endFrame()
                }
                modal.show(main)
                repeat(3) { frame() }
                "Level".forEach { io.addInputCharacter(it.code) }
                repeat(3) { frame() }
                assertEquals("Main", main.name)

                val button = UiProbe.lastFrame.last { "dialog.scene.rename_confirm" in it.node.keys }
                io.addMousePosEvent(button.centerX, button.centerY)
                frame()
                io.addMouseButtonEvent(0, true)
                frame()
                io.addMouseButtonEvent(0, false)
                repeat(2) { frame() }
            } finally {
                UiProbe.active = false
            }
        }
        assertEquals("Level", main.name)
    }

    @Test
    fun renameRequest_IsNullForAPrefabStage() {
        val stage = Scene("Crate").also { it.prefabSource = PrefabSource(File(projectDir, "Crate.prefab"), "crate") }

        assertNull(sceneRename(stage, "Barrel"))
        assertEquals("Level", sceneRename(main, " Level "))
    }

    @Test
    fun anInvalidName_IsRefusedInTheOpenDialog() {
        setUp()
        EditorViews.sceneRename.prompt(main)

        listOf("Bad?Name", "Bad\"Name", "a/b", "CON").forEach { assertFalse(tabBar.renameModal.submit(it), it) }

        assertSame(main, tabBar.renameModal.target, "still open")
        assertEquals("Main", main.name)
    }
}
