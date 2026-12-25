package com.pafoid.skate.editor.project

import com.pafoid.skate.editor.gizmos.EditorCamera
import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.SceneOps
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.editor.systems.CloseGuard
import com.pafoid.skate.editor.systems.CloseTarget
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.PlayMode
import com.pafoid.skate.editor.systems.UnsavedAssetRegistry
import com.pafoid.skate.editor.systems.UnsavedScenes
import com.pafoid.skate.editor.systems.afterSceneWrites
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.PlayRequest
import com.pafoid.skate.editor.ui.handlers.PlayModeHandler
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabSource
import com.pafoid.skate.engine.events.EngineAction
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.io.File
import kotlin.io.path.createTempDirectory

class ScenesInPlayTest {
    enum class Verb { RENAME, DELETE, SAVE, SAVE_AS, DUPLICATE, TEST_FLAG, CREATE, MOVE_FILE, RENAME_FILE, DELETE_FILE }

    enum class Closing { CLOSE_PROJECT, OPEN_PROJECT, NEW_PROJECT, QUIT }

    private val dir = createTempDirectory("skate-scenes-in-play").toFile().absoluteFile.normalize()
    private val settings = NewProjectSettings(template = EmptyTemplate.ID, copyEngineDefaults = false)
    private val session = headlessEditorSession(
        ProjectCreator(Serializer())
            .create("Played", dir, settings, PrefabsGenerator(Engine(), loadAssets = false))
            .getOrThrow().getProjectFile(),
    )
    private val scenes = session.engine.sceneManager
    private val camera = mockk<EditorCamera>(relaxed = true).also {
        every { it.camera } returns CameraComponent()
        every { it.transform } returns Transform()
    }
    private val tabs = SceneTabs(
        session.engine, session.projects, camera, session, pickSceneFile = { File(dir, "Elsewhere.scene").path },
    ).also { it.start() }
    private val editorGuard = CloseGuard(
        UnsavedAssetRegistry().also {
            it.register(UnsavedScenes.source({ scenes.openScenes }, session::sceneRef, tabs::save))
        },
        { session.engine.sceneManager.isWritingScenes },
        session.engine::afterSceneWrites,
    )
    private val deleteFiles = DeleteFileConfirmation(object : StepExecutor {
        override fun background(block: () -> Unit) = block()
        override fun main(block: () -> Unit) = block()
    })
    private val lifecycle = ProjectLifecycle(
        session.engine, session.projects, mockk<EditorSettingsManager>(relaxed = true), session.engine.stringManager,
        closeGuard = editorGuard, session = session,
        deleteFiles = deleteFiles,
    ).also { it.start() }
    private val play = PlayModeHandler(session.engine, session.undoRedo).also { it.init() }
    private val file: File
    private var quit = false

    init {
        EditorViews.play = play
        session.engine.eventSystem.subscribe<EngineAction.SetRuntimePlaying> {
            session.engine.runtimePlaying = it.playing
        }
        assertTrue(session.run(SceneOps.create, SceneOps.Create("Second")) is OpResult.Ok)
        val main = session.scene("MainScene")
        scenes.switchScene(main)
        file = main.sourceFile.orFail()
        main.addChild(GameObject("EditedBeforePlay"))
        main.isDirty = true
    }

    @AfterEach
    fun cleanup() {
        play.shutdown()
        lifecycle.close()
        tabs.close()
        EditorViews.reset()
        session.close()
        dir.deleteRecursively()
    }

    private fun startPlay(): Scene {
        play.request(PlayRequest.Play)
        play.update()
        assertEquals(PlayMode.PLAYING, play.mode)
        return session.scene("MainScene").also { it.addChild(GameObject("SpawnedInPlay")) }
    }

    private fun stopPlay() {
        play.update()
        play.request(PlayRequest.Stop)
        play.update()
        scenes.flushSaves()
    }

    private fun run(verb: Verb, scene: Scene) = when (verb) {
        Verb.RENAME -> EditorViews.scenes.rename(scene, "Arena")
        Verb.DELETE -> EditorViews.scenes.delete(scene)
        Verb.SAVE -> EditorViews.scenes.save(scene)
        Verb.SAVE_AS -> EditorViews.scenes.saveAs(scene)
        Verb.DUPLICATE -> EditorViews.scenes.duplicateAsTest(scene)
        Verb.TEST_FLAG -> EditorViews.scenes.setTest(scene, true)
        Verb.CREATE -> EditorViews.scenes.create()
        Verb.MOVE_FILE -> {
            val target = File(file.parentFile, "Levels").apply { mkdirs() }
            EditorViews.project.moveFile(file.path, target.path)
        }
        Verb.RENAME_FILE -> EditorViews.project.renameFile(file.path, "Renamed.scene")
        Verb.DELETE_FILE -> {
            EditorViews.project.deleteFile(file.path)
            assertEquals(listOf(session.projectFile.name), deleteFiles.pending?.users)
            deleteFiles.pending?.confirm()
        }
    }

    private fun writtenScenes() = dir.walkTopDown().filter { it.extension == "scene" }.toList()

    private fun editedScene() = scenes.openScenes.single { s -> s.children.any { it.name == "EditedBeforePlay" } }

    @ParameterizedTest
    @EnumSource
    fun ASceneVerbDuringPlay_KeepsTheEditedScene_AndWritesNothingOfThePlayedOne(verb: Verb) {
        run(verb, startPlay())
        stopPlay()
        if (verb == Verb.DELETE_FILE) {
            assertFalse(file.exists())
            assertTrue(session.undo(), "Undo brings the file back after Stop")
        }

        assertEquals(emptyList<File>(), writtenScenes().filter { "SpawnedInPlay" in it.readText() })
        val edited = editedScene()
        val saved = edited.sourceFile.orFail()
        assertTrue(saved.isFile, "$saved")
        assertTrue(edited.isDirty || "EditedBeforePlay" in saved.readText())

        val stored = session.project.scenesPath.map(::File)
        assertTrue(saved in stored, "$saved in $stored")
        assertTrue(stored.all { it.isFile }, "$stored")
    }

    @Test
    fun RenamingDuringPlay_StopsPlay_AndRenamesTheEditedScene() {
        run(Verb.RENAME, startPlay())
        play.update()
        scenes.flushSaves()

        assertEquals(PlayMode.EDIT, play.mode)
        val renamed = File(file.parentFile, "Arena.scene")
        assertEquals("Arena", editedScene().name)
        assertEquals(renamed, editedScene().sourceFile)
        assertTrue("EditedBeforePlay" in renamed.readText())
        assertTrue(!file.exists())

        assertTrue(session.undo())
        scenes.flushSaves()
        assertEquals("MainScene", editedScene().name)
        assertTrue("EditedBeforePlay" in file.readText())
    }

    private fun requestInPlay(way: Closing) {
        val other = ProjectCreator(Serializer())
            .create("Other", dir, settings, PrefabsGenerator(Engine(), loadAssets = false))
            .getOrThrow().getProjectFile()
        startPlay()
        when (way) {
            Closing.CLOSE_PROJECT -> EditorViews.project.closeProject()
            Closing.OPEN_PROJECT -> EditorViews.project.open(other.path)
            Closing.NEW_PROJECT -> EditorViews.project.create(NewProject("Next", dir.path, settings))
            Closing.QUIT -> editorGuard.request(CloseTarget.EDITOR) { quit = true }
        }
        play.update()
        assertEquals(listOf("MainScene"), editorGuard.unsaved().map { it.name })
    }

    private fun awaitClosed(way: Closing) {
        fun closed() = if (way == Closing.QUIT) quit else scenes.openScenes.none { it.sourceFile == file }
        val deadline = System.nanoTime() + TIMEOUT_NANOS
        while (!closed() && System.nanoTime() < deadline) {
            session.engine.jobSystem.update()
            Thread.sleep(5)
        }
        assertTrue(closed())
        scenes.flushSaves()
    }

    @ParameterizedTest
    @EnumSource
    fun DiscardDuringPlay_LeavesTheFileAsItWas(way: Closing) {
        scenes.flushSaves()
        val before = file.readText()
        requestInPlay(way)
        editorGuard.discard()
        awaitClosed(way)
        assertEquals(before, file.readText())
    }

    @ParameterizedTest
    @EnumSource
    fun SaveAllDuringPlay_WritesTheEditedScene(way: Closing) {
        requestInPlay(way)
        editorGuard.saveAll()
        awaitClosed(way)
        assertTrue("EditedBeforePlay" in file.readText())
        assertFalse("SpawnedInPlay" in file.readText())
    }

    @Test
    fun APrefabTab_IsStillThePrefab_AfterPlayAndStop() {
        val prefab = File(dir, "Crate.prefab")
        scenes.openScene(Scene("Crate").also { it.prefabSource = PrefabSource(prefab, "crate") })
        scenes.switchScene(session.scene("MainScene"))
        startPlay()
        stopPlay()

        val restored = scenes.openScenes.single { it.name == "Crate" }
        assertEquals(prefab, restored.prefabSource?.file)
    }

    private companion object {
        const val TIMEOUT_NANOS = 60_000_000_000L
    }
}
