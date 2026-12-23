package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SceneManagerBackgroundSaveTest {
    @TempDir
    lateinit var dir: File

    private val serializer = Serializer()
    private val events = EventSystem()
    private val logger = mockk<LoggerService>(relaxed = true)
    private val manager = SceneManager(mockk(relaxed = true), events, serializer, mockk(relaxed = true), logger)
    private val failures = mutableListOf<SceneAction.SaveFailed>().also { list -> events.subscribe<SceneAction.SaveFailed> { list += it } }

    private val saved = mutableListOf<Scene>().also { list -> events.subscribe<SceneAction.Saved> { list += it.scene } }

    private fun dirty(name: String = "Level") = Scene(name).also { it.addChild(GameObject("Box")); it.isDirty = true }

    @Test
    fun Save_DoesNoFileIoOnTheCallingThread() {
        val io = mutableListOf<String>()
        val release = CountDownLatch(1)
        manager.sceneWriter = SceneWriter { file, text ->
            release.await(5, TimeUnit.SECONDS)
            io += Thread.currentThread().name
            SceneWriter.writeAtomically(file, text)
        }
        val scenes = File(dir, "Scenes")
        val scene = dirty()

        assertTrue(manager.saveScene(scene, scenes.path))

        assertFalse(scenes.exists(), "the folder is created by the writer, not by the caller")
        assertFalse(scene.isDirty, "the scene's state was taken: it is saved as far as the editor is concerned")
        release.countDown()
        manager.flushSaves()
        assertEquals(listOf(SceneWriter.THREAD_NAME), io)
        val saved = serializer.decodeFile<Scene>(FileKind.SCENE, File(scenes, "Level.scene").readText())
        assertEquals(listOf("Box"), saved.children.map { it.name })
        assertTrue(failures.isEmpty())
    }

    @Test
    fun Save_ReadsTheSceneBeforeReturning_LaterEditsAreNotInTheFile() {
        val release = CountDownLatch(1)
        manager.sceneWriter = SceneWriter { file, text -> release.await(5, TimeUnit.SECONDS); SceneWriter.writeAtomically(file, text) }
        val scene = dirty()

        manager.saveScene(scene, dir.path)
        scene.addChild(GameObject("AfterSave"))
        release.countDown()
        manager.flushSaves()

        assertFalse(File(dir, "Level.scene").readText().contains("AfterSave"))
    }

    @Test
    fun FailedWrite_MarksDirtyAgainAndPublishesSaveFailed() {
        manager.sceneWriter = SceneWriter { _, _ -> throw IOException("Access is denied") }
        val scene = dirty()

        assertTrue(manager.saveScene(scene, dir.path))
        manager.flushSaves()

        assertTrue(scene.isDirty)
        assertTrue(saved.isEmpty())
        val failure = failures.single()
        assertEquals(scene, failure.scene)
        assertTrue(failure.reason.contains("Level.scene") && failure.reason.contains("Access is denied"), failure.reason)
        verify { logger.logEditor(match { it.contains("Failed to save scene") }, LogLevel.ERROR) }
    }

    @Test
    fun Completion_RunsThroughTheMainThreadPoster() {
        val posted = mutableListOf<() -> Unit>()
        manager.mainThreadPoster = { posted += it }
        manager.sceneWriter = SceneWriter { _, _ -> throw IOException("disk full") }
        val scene = dirty()

        manager.saveScene(scene, dir.path)
        manager.flushSaves()

        assertFalse(scene.isDirty, "nothing changes until the main thread runs the completion")
        assertTrue(failures.isEmpty())
        posted.single().invoke()
        assertTrue(scene.isDirty)
        assertEquals(1, failures.size)
    }

    @Test
    fun Save_PublishesSavedOnce_OnTheMainThread_WhenTheFileIsComplete() {
        val posted = mutableListOf<() -> Unit>()
        manager.mainThreadPoster = { posted += it }
        val scene = dirty()

        manager.saveScene(scene, dir.path)
        manager.flushSaves()

        assertTrue(File(dir, "Level.scene").isFile)
        assertTrue(saved.isEmpty())
        posted.single().invoke()
        assertEquals(listOf(scene), saved)
        assertTrue(failures.isEmpty())
    }

    @Test
    fun PlaySnapshot_CapturedAndRestored_PublishesNoSave() {
        val scene = dirty()
        manager.openScene(scene)

        ScenePlaySnapshot.capture(scene, serializer).restore(manager, serializer, scene)
        manager.flushSaves()

        assertTrue(saved.isEmpty())
    }

    @Test
    fun TwoSaves_LandInOrder() {
        val scene = dirty()
        manager.saveScene(scene, dir.path)
        scene.addChild(GameObject("Second"))
        manager.saveScene(scene, dir.path)
        manager.flushSaves()

        assertTrue(File(dir, "Level.scene").readText().contains("Second"))
    }

    @Test
    fun WriteAtomically_ReplacesTheFileAndLeavesNoTempFile() {
        val file = File(dir, "Nested/Level.scene")
        SceneWriter.writeAtomically(file, "one")
        SceneWriter.writeAtomically(file, "two")

        assertEquals("two", file.readText())
        assertEquals(listOf("Level.scene"), file.parentFile.list().orFail().toList())
    }
}
