package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class SceneSaveFailedDialogTest {
    @TempDir
    lateinit var projectDir: File

    private val rig = EditorSceneRig()
    private val events = rig.events
    private val sceneManager = rig.sceneManager

    @Test
    fun FailedBackgroundWrite_ShowsTheSaveSceneError() {
        rig.sceneActions(projectIn(projectDir))
        val shown = mutableListOf<EditorError>()
        events.subscribe<EditorError> { shown += it }
        val notAFolder = File(projectDir, "Scenes").also { it.writeText("a file where the folder should be") }
        val scene = Scene("Main").also { it.isDirty = true }

        assertTrue(sceneManager.saveScene(scene, notAFolder.path))
        sceneManager.flushSaves()

        assertEquals("error.save_scene.title", shown.single().titleKey)
        assertTrue(shown.single().detail.orFail().contains("Main.scene"), shown.single().detail)
        assertTrue(scene.isDirty)
    }
}
