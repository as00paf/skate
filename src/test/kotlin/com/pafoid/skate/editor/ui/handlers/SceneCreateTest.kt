package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.events.SceneAction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class SceneCreateTest {
    @TempDir
    lateinit var projectDir: File

    private val rig = EditorSceneRig()
    private val events = rig.events
    private val sceneManager = rig.sceneManager
    private val undo = rig.undo
    private val main = Scene("Main")

    private fun setUp(pick: (Scene) -> String? = { null }) {
        rig.sceneActions(projectIn(projectDir), pick)
        sceneManager.openScene(main)
    }

    private fun scenesDir() = ProjectLayout.scenesDir(projectDir)

    private fun entries() = scenesDir().listFiles().orEmpty().map { it.name }.sorted()

    @Test
    fun SceneCreate_OneRequest_OpensOneSceneAndWritesOneFile() {
        setUp()

        events.publish(SceneAction.CreateRequested)

        assertEquals(listOf("Main", "NewScene_1"), sceneManager.openScenes.map { it.name })
        assertEquals("NewScene_1", sceneManager.currentScene?.name)
        assertEquals(listOf("NewScene_1.scene"), entries())
        assertTrue(File(scenesDir(), "NewScene_1.scene").isFile, "the scene is a file, not a folder")
    }

    @Test
    fun SceneCreate_TwoRequests_NumberTheScenes() {
        setUp()

        events.publish(SceneAction.CreateRequested)
        events.publish(SceneAction.CreateRequested)

        assertEquals(listOf("Main", "NewScene_1", "NewScene_2"), sceneManager.openScenes.map { it.name })
        assertEquals(listOf("NewScene_1.scene", "NewScene_2.scene"), entries())
    }

    @Test
    fun SceneCreate_Undo_ClosesSceneDeletesFileAndReturnsToPrevious() {
        setUp()
        events.publish(SceneAction.CreateRequested)

        undo.undo()

        assertEquals(listOf("Main"), sceneManager.openScenes.map { it.name })
        assertSame(main, sceneManager.currentScene)
        assertEquals(emptyList<String>(), entries())
    }

    @Test
    fun SceneCreate_Redo_CreatesItAgainOnce() {
        setUp()
        events.publish(SceneAction.CreateRequested)
        undo.undo()

        undo.redo()

        assertEquals(listOf("Main", "NewScene_1"), sceneManager.openScenes.map { it.name })
        assertEquals(listOf("NewScene_1.scene"), entries())
    }

    @Test
    fun SceneSaveAs_WritesThePickedFileThroughTheOperation() {
        val target = File(projectDir, "Other.scene")
        setUp(pick = { target.path })

        events.publish(SceneAction.SaveAsRequested(main))

        assertTrue(target.isFile)
        assertEquals("Other", main.name)
    }

    @Test
    fun SceneSaveAs_Cancelled_WritesNothing() {
        setUp(pick = { null })

        events.publish(SceneAction.SaveAsRequested(main))

        assertEquals("Main", main.name)
        assertEquals(emptyList<String>(), projectDir.listFiles().orEmpty().filter { it.extension == "scene" }.map { it.name })
    }

    @Test
    fun SceneCreate_PlusButton_IsATabButtonNotATab() {
        // A "+" tab stays selected for a frame after the click, so beginTabItem fired twice per click
        val source = File("src/main/kotlin/com/pafoid/skate/editor/imgui/EditorScenesTabBar.kt").readText()

        assertTrue(Regex("""tabItemButton\(\s*Icons\.PLUS""").containsMatchIn(source))
        assertFalse(Regex("""beginTabItem\(\s*Icons\.PLUS""").containsMatchIn(source))
    }
}
