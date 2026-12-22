package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.prefab.PrefabSource
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class PrefabStageRenameTest {
    @AfterEach
    fun resetViews() = EditorViews.reset()

    @TempDir
    lateinit var projectDir: File

    private val rig = EditorSceneRig()
    private val events = rig.events
    private val sceneManager = rig.sceneManager
    private val undo = rig.undo

    private fun setUp() {
        rig.sceneActions(projectIn(projectDir))
    }

    @Test
    fun renamingAPrefabStage_IsRefused_AndWritesNothing() {
        setUp()
        val prefabFile = File(projectDir, "Assets/Prefabs/Crate.prefab")
        val stage = Scene("Crate").also { it.prefabSource = PrefabSource(prefabFile, "crate") }
        sceneManager.openScene(stage)

        EditorViews.scenes.rename(stage, "Barrel")

        assertEquals("Crate", stage.name)
        assertFalse(prefabFile.exists(), "the stage was not saved to its .prefab")
        assertEquals(0, undo.getUndoCount())
    }

    @Test
    fun renamingASceneStillWorks() {
        setUp()
        val scene = Scene("Main")
        sceneManager.openScene(scene)

        EditorViews.scenes.rename(scene, "Level")

        assertEquals("Level", scene.name)
        assertEquals(1, undo.getUndoCount())
    }
}
