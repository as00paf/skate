package com.pafoid.skate.editor.project

import com.pafoid.skate.editor.gizmos.EditorCamera
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.SceneOps
import com.pafoid.skate.editor.scripting.ScriptConflicts
import com.pafoid.skate.editor.scripting.ScriptDocument
import com.pafoid.skate.editor.scripting.ScriptTabs
import com.pafoid.skate.editor.systems.CloseGuard
import com.pafoid.skate.editor.systems.CloseTarget
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.systems.UnsavedAssetRegistry
import com.pafoid.skate.editor.systems.UnsavedScenes
import com.pafoid.skate.editor.systems.afterSceneWrites
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.windows.scripting.ScriptEditorWindow
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.io.File
import kotlin.io.path.createTempDirectory

class CloseSceneTabsTest {
    enum class Way { ONE_TAB, OTHER_TABS, ALL_TABS, PROJECT, NEW_PROJECT, QUIT }

    enum class ScriptAnswer(val onDisk: String, val inTab: String, val answer: ScriptConflicts.() -> Unit) {
        KEEP_MINE("mine", "mine", ScriptConflicts::keepMine),
        LOAD_THEIRS("theirs", "theirs", ScriptConflicts::loadTheirs),
        CANCEL("theirs", "mine", ScriptConflicts::cancel),
    }

    private val dir = createTempDirectory("skate-close-tabs").toFile()
    private val settings = NewProjectSettings(template = EmptyTemplate.ID, copyEngineDefaults = false)
    private val session = run {
        val project = ProjectCreator(Serializer())
            .create("Tabs", dir, settings, PrefabsGenerator(Engine(), loadAssets = false))
            .getOrThrow().getProjectFile()
        val engine = Engine(referenceOnlyAssets = true)
        val projects = ProjectManager(engine)
        assertTrue(projects.openProjectFile(project), projects.lastError)
        EditorSession(engine, projects, UndoRedoManager(engine.eventSystem, engine.logger))
    }
    private val scenes = session.engine.sceneManager
    private val camera = mockk<EditorCamera>(relaxed = true).also {
        every { it.camera } returns CameraComponent()
        every { it.transform } returns Transform()
    }
    private val tabs = SceneTabs(session.engine, session.projects, camera, session).also { it.start() }
    private val unsavedAssets = UnsavedAssetRegistry().also {
        it.register(UnsavedScenes.source({ scenes.openScenes }, Scene::name, tabs::save))
    }
    private val editorGuard = CloseGuard(
        unsavedAssets,
        { session.engine.sceneManager.isWritingScenes },
        session.engine::afterSceneWrites,
    )
    private val lifecycle = ProjectLifecycle(
        session.engine, session.projects, mockk<EditorSettingsManager>(relaxed = true), session.engine.stringManager,
        closeGuard = editorGuard, session = session,
    ).also { it.start() }
    private val kept: Scene
    private val changed: Scene
    private var quit = false

    init {
        assertTrue(session.run(SceneOps.create, SceneOps.Create("Changed")) is OpResult.Ok)
        kept = scenes.openScenes.first()
        changed = session.scene("Changed")
        changed.addChild(GameObject("NewCube"))
        changed.isDirty = true
        kept.isDirty = false
    }

    @AfterEach
    fun cleanup() {
        lifecycle.close()
        tabs.close()
        EditorViews.reset()
        session.close()
        dir.deleteRecursively()
    }

    private fun request(way: Way) = when (way) {
        Way.ONE_TAB -> EditorViews.scenes.close(changed)
        Way.OTHER_TABS -> EditorViews.scenes.closeOthers(kept)
        Way.ALL_TABS -> EditorViews.scenes.closeAll()
        Way.PROJECT -> EditorViews.project.closeProject()
        Way.NEW_PROJECT -> EditorViews.project.create(NewProject("Next", dir.path, settings))
        Way.QUIT -> { editorGuard.request(CloseTarget.EDITOR) { quit = true }; Unit }
    }

    private fun guard(way: Way) = if (way <= Way.ALL_TABS) tabs.closeGuard else editorGuard

    private fun await(done: () -> Boolean) {
        val deadline = System.nanoTime() + TIMEOUT_NANOS
        while (!done() && System.nanoTime() < deadline) {
            session.engine.jobSystem.update()
            Thread.sleep(5)
        }
    }

    private fun awaitClosed(way: Way) {
        await { if (way == Way.QUIT) quit else changed !in scenes.openScenes }
        if (way == Way.QUIT) assertTrue(quit) else assertFalse(changed in scenes.openScenes)
        if (way <= Way.OTHER_TABS) assertEquals(listOf(kept), scenes.openScenes)
    }

    private fun isWritten(file: File): Boolean {
        scenes.flushSaves()
        return "NewCube" in file.readText()
    }

    @ParameterizedTest
    @EnumSource
    fun AChangedScene_IsAskedAbout_AndTheAnswerIsFollowed(way: Way) {
        val file = changed.sourceFile.orFail()
        request(way)
        assertEquals(listOf("Changed"), guard(way).unsaved().map { it.name })
        assertEquals(listOf(kept, changed), scenes.openScenes)

        guard(way).cancel()
        assertEquals(listOf(kept, changed), scenes.openScenes)
        assertTrue(changed.isDirty)
        assertFalse(quit || isWritten(file))

        request(way)
        guard(way).saveAll()
        assertEquals(listOf("Changed"), guard(way).unsaved().map { it.name })
        awaitClosed(way)
        assertTrue(isWritten(file))
    }

    @ParameterizedTest
    @EnumSource
    fun ASceneThatCouldNotBeWritten_StaysOpenAndUnsaved_UntilItIsWritten(way: Way) {
        scenes.flushSaves()
        val file = changed.sourceFile.orFail()
        assertTrue(file.delete())
        File(file, "blocker").mkdirs()

        request(way)
        guard(way).saveAll()
        await { guard(way).pending == null || guard(way).failed.isNotEmpty() }
        assertEquals(listOf("Changed"), guard(way).failed.map { it.name })
        assertEquals(listOf(kept, changed), scenes.openScenes)
        assertTrue(changed.isDirty)
        assertFalse(quit)

        assertTrue(file.deleteRecursively())
        guard(way).saveAll()
        awaitClosed(way)
        assertTrue(isWritten(file))
    }

    @ParameterizedTest
    @EnumSource
    fun ClosingWhileASaveIsBeingWritten_AsksWhenTheWriteFails(way: Way) {
        scenes.flushSaves()
        val file = changed.sourceFile.orFail()
        assertTrue(file.delete())
        File(file, "blocker").mkdirs()

        EditorViews.scenes.save(changed)
        assertFalse(changed.isDirty)
        request(way)
        assertTrue(changed in scenes.openScenes)
        await { guard(way).pending != null }

        assertEquals(listOf("Changed"), guard(way).unsaved().map { it.name })
        assertEquals(listOf(kept, changed), scenes.openScenes)
        assertTrue(changed.isDirty)
        assertFalse(quit)
    }

    @ParameterizedTest
    @EnumSource
    fun ClosingWhileASaveIsBeingWritten_ClosesOnceItIsWritten(way: Way) {
        val file = changed.sourceFile.orFail()
        EditorViews.scenes.save(changed)
        request(way)
        awaitClosed(way)
        assertNull(guard(way).pending)
        assertTrue(isWritten(file))
    }

    @ParameterizedTest
    @EnumSource
    fun AnsweringTheScriptQuestion_WhileTheSceneIsBeingWritten_ClosesOnceBothAreSaved(given: ScriptAnswer) {
        val conflicts = ScriptConflicts {
            if (editorGuard.pending != null && editorGuard.unsaved().isEmpty()) editorGuard.saveAll()
        }
        val scripts = ScriptTabs()
        EditorViews.session = session
        ScriptEditorWindow(session.engine, session.projects, mockk(relaxed = true), scripts, conflicts)
            .also { unsavedAssets.register(it::unsavedAssets) }
        val script = File(session.projects.getProjectDirectory(), "Assets/Scripts/Spin.lua")
        script.parentFile.mkdirs()
        script.writeText("old")
        val document = scripts.open(ScriptDocument.load(script)).also { it.edit("mine") }
        script.writeText("theirs")
        var closes = 0

        editorGuard.request(CloseTarget.EDITOR) { closes++ }
        editorGuard.saveAll()
        assertTrue(scenes.isWritingScenes && editorGuard.saving)
        assertEquals(document, conflicts.current?.document)
        given.answer(conflicts)
        assertNull(conflicts.current)
        assertTrue(scenes.isWritingScenes && editorGuard.saving)
        assertEquals(0, closes)

        await { !editorGuard.saving }
        val cancelled = given == ScriptAnswer.CANCEL
        assertEquals(if (cancelled) 0 else 1, closes)
        assertEquals(if (cancelled) CloseTarget.EDITOR else null, editorGuard.pending)
        assertEquals(if (cancelled) listOf("Spin.lua") else emptyList(), editorGuard.failed.map { it.name })
        assertEquals(given.onDisk to given.inTab, script.readText() to document.text)
        assertFalse(changed.isDirty)
        assertTrue(isWritten(changed.sourceFile.orFail()))
    }

    @ParameterizedTest
    @EnumSource
    fun Discard_ClosesWithoutWriting(way: Way) {
        val file = changed.sourceFile.orFail()
        request(way)
        guard(way).discard()
        awaitClosed(way)
        assertFalse(isWritten(file))
    }

    @Test
    fun OnlyTheTabsBeingClosed_AreAskedAbout() {
        EditorViews.scenes.closeOthers(changed)
        assertNull(tabs.closeGuard.pending)
        assertEquals(listOf(changed), scenes.openScenes)
        assertTrue(changed.isDirty)
    }

    @Test
    fun Undo_AfterClosingTheOtherTabs_KeepsANewSceneAndItsFile() {
        kept.isDirty = false
        tabs.save(changed)
        EditorViews.scenes.closeOthers(changed)
        await { kept !in scenes.openScenes }
        session.undo()
        assertEquals(listOf(changed), scenes.openScenes)
        assertTrue(isWritten(changed.sourceFile.orFail()))

        EditorViews.scenes.close(changed)
        session.undo()
        assertTrue(isWritten(changed.sourceFile.orFail()))
    }

    private companion object {
        const val TIMEOUT_NANOS = 60_000_000_000L
    }
}
