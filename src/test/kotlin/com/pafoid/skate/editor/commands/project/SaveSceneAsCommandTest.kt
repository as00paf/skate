package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.events.SceneAction
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class SaveSceneAsCommandTest {
    @TempDir
    lateinit var dir: File

    private val saved = mutableListOf<Scene>()
    private val events = EventSystem().apply { subscribe<SceneAction.Saved> { saved += it.scene } }
    private val scenes =
        SceneManager(mockk(relaxed = true), events, Serializer(), mockk(relaxed = true), mockk(relaxed = true))
    private val scene = Scene("Level")

    private fun saveAs(file: File) =
        SaveSceneAsCommand(scene, file.path, scenes, mockk(relaxed = true)).also { it.execute() }

    @Test
    fun SaveAs_PublishesSavedOnce() {
        assertTrue(saveAs(File(dir, "Copy.scene")).wasSuccessful())
        assertEquals(listOf(scene), saved)
    }

    @Test
    fun AFailedSaveAs_PublishesNothing() {
        val notAFolder = File(dir, "file").also { it.writeText("") }
        assertFalse(saveAs(File(notAFolder, "Copy.scene")).wasSuccessful())
        assertTrue(saved.isEmpty())
        assertEquals("Level", scene.name)
    }
}
