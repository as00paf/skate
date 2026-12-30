package com.pafoid.skate.editor.vcs

import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.loading.LoadingRunner
import com.pafoid.skate.editor.loading.WorkerStepExecutor
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.EntityOps
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.operations.ProjectSettingsOps
import com.pafoid.skate.editor.operations.SaveOps
import com.pafoid.skate.editor.operations.SceneOps
import com.pafoid.skate.editor.project.DiskWatch
import com.pafoid.skate.editor.project.ProjectLifecycle
import com.pafoid.skate.editor.systems.DiskConflicts
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.SceneEdits
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.WindowControls
import com.pafoid.skate.editor.ui.windows.vcs.BranchStatusButton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.io.path.createTempDirectory

class ResolveConflictsFlowTest {
    private class Windows : WindowControls by WindowControls.None {
        val open = mutableSetOf<String>()
        val openings = mutableListOf<String>()

        override fun show(name: String) {
            if (open.add(name)) openings += name
        }

        override fun hide(name: String) {
            open -= name
        }

        override fun showDefault() = open.clear()
        override fun hideAll() = open.clear()
    }

    private val dir = createTempDirectory("skate-resolve-flow").toFile()
    private val projectFile = ProjectCreator(Serializer())
        .create(
            "Merge", dir, NewProjectSettings(template = EmptyTemplate.ID, copyEngineDefaults = false),
            PrefabsGenerator(Engine(), loadAssets = false),
        ).getOrThrow().getProjectFile().absoluteFile
    private val engine = Engine(referenceOnlyAssets = true)
    private val projects = ProjectManager(engine).also { assertTrue(it.openProjectFile(projectFile), it.lastError) }
    private val edits = SceneEdits(engine.sceneManager, engine.eventSystem)
    private val undo = UndoRedoManager(engine.eventSystem, engine.logger, edits)
    private val session = EditorSession(engine, projects, undo)
    private val executor = WorkerStepExecutor()
    private val loading = LoadingRunner(engine.eventSystem, executor)
    private val vcs = VcsSession({ projectFile.parentFile }, VcsRunner.Immediate)
    private val windows = Windows()
    private val questions = DiskConflicts {}
    private val reloadedAlone = mutableListOf<String>()
    private val errors = mutableListOf<EditorError>()
    private var opened = 0
    private var now = 0L
    private val watch = DiskWatch(session.disk, executor, { loading.isRunning || vcs.state.busy }, { now })
    private val branchButton = BranchStatusButton(
        mockk(relaxed = true), vcs, mockk(relaxed = true), projects::hasProject,
        playing = { false }, unsavedChanges = ::unsaved,
    )
    private val controller = VcsController(
        engine.eventSystem, undo, vcs, { false }, ::unsaved, { projectFile.path }, engine.logger,
    )

    init {
        EditorViews.windows = windows
        session.disk.ask = questions::ask
        session.disk.onReloaded = { reloadedAlone += it.name }
        engine.eventSystem.subscribe<ProjectEvent.Opened> { opened++ }
        engine.eventSystem.subscribe<EditorError> { errors += it }
        ProjectLifecycle(
            engine, projects, mockk(relaxed = true), mockk(relaxed = true), loading, session = session,
        ).start()
        controller.start()
    }

    @AfterEach
    fun cleanup() {
        EditorViews.reset()
        executor.shutdown()
        session.close()
        dir.deleteRecursively()
    }

    private fun unsaved() = session.scenes.any { it.isDirty } || projects.hasUnsavedSettings

    private fun frames() = repeat(20) {
        engine.jobSystem.update()
        executor.frame()
        branchButton.update()
        now += 1000
        watch.update()
    }

    private fun ok(op: Operation<*>, args: String) {
        val result = op.invoke(session, Json.parseToJsonElement(args).jsonObject)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
    }

    private fun addToBothScenes(name: String) {
        session.scenes.map { it.name }.forEach { scene ->
            ok(EntityOps.create, """{"scene":"$scene","name":"$name"}""")
            ok(SaveOps.saveScene, """{"scene":"$scene"}""")
        }
        while (engine.sceneManager.isWritingScenes) {
            engine.jobSystem.update()
            Thread.sleep(2)
        }
        vcs.refresh()
        EditorViews.vcs.commit(name, vcs.state.changes.map { it.path })
        frames()
    }

    @Test
    fun UnsavedProjectSettings_StopASwitch() {
        EditorViews.vcs.initialize("first")
        val trunk = vcs.state.branches?.current
        EditorViews.vcs.createBranch("feature", from = null, checkout = false)
        ok(ProjectSettingsOps.setTargetFps, """{"fps":30}""")

        EditorViews.vcs.switchBranch("feature")
        frames()

        assertEquals(trunk, vcs.state.branches?.current)
        assertEquals("vcs.error.unsaved_changes", errors.single().messageKey)
        assertEquals(30, session.project.targetFps)
    }

    private fun has(scene: String, name: String) = session.scene(scene).children.any { it.name == name }

    @Test
    fun TwoConflictingScenes_AreSolvedInOneOpeningOfTheWindow() {
        val main = session.scenes.single().name
        ok(SceneOps.create, """{"name":"Level2"}""")
        EditorViews.vcs.initialize("first")
        val trunk = vcs.state.branches?.current.orFail()
        EditorViews.vcs.createBranch("feature", from = null, checkout = true)
        addToBothScenes("Theirs")
        EditorViews.vcs.switchBranch(trunk)
        frames()
        assertFalse(has(main, "Theirs"))
        addToBothScenes("Mine")
        assertEquals(1, opened, "a switch loads the project once")

        EditorViews.vcs.merge("feature")
        frames()
        assertTrue(VcsWindows.CONFLICTS in windows.open)
        val (first, second) = vcs.state.conflicts.also { assertEquals(2, it.size) }

        EditorViews.vcs.resolve(listOf(first), Resolution.THEIRS)
        frames()
        assertEquals(listOf(second), vcs.state.conflicts)
        assertTrue(VcsWindows.CONFLICTS in windows.open)
        EditorViews.vcs.resolve(listOf(second), Resolution.MINE)
        frames()

        assertEquals(listOf(VcsWindows.CONFLICTS), windows.openings)
        assertTrue(VcsWindows.CONFLICTS in windows.open && !vcs.state.hasConflicts)
        assertTrue(has("Level2", "Theirs") && has(main, "Mine"))
        assertEquals(4, opened, "the merge and each choice load the project once")
        assertNull(questions.current)
        assertEquals(emptyList<String>(), reloadedAlone)
        assertEquals(emptyList<EditorError>(), errors)
    }
}
