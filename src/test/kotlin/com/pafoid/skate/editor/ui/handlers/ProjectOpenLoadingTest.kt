package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.events.LoadingEvent
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.loading.LoadingRunner
import com.pafoid.skate.editor.loading.LoadingScreenState
import com.pafoid.skate.editor.loading.WorkerStepExecutor
import com.pafoid.skate.editor.project.NewProject
import com.pafoid.skate.editor.project.ProjectLifecycle
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.RecordingWindows
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.SceneManager
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Collections

class ProjectOpenLoadingTest {
    // Not @TempDir: copied bundled assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir: File = kotlin.io.path.createTempDirectory("skate-open-loading").toFile()

    private val serializer = Serializer()
    private val events = EventSystem()
    private val sceneManager = SceneManager(mockk(relaxed = true), events, serializer, mockk(relaxed = true), mockk(relaxed = true))
    private val mainThread = Thread.currentThread().name
    private val readThreads: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val logger = mockk<LoggerService>(relaxed = true).also { logger ->
        every { logger.logEditor(any(), any()) } answers {
            if (firstArg<String>().startsWith("Opening project")) readThreads += Thread.currentThread().name
        }
    }
    private val engine = mockk<Engine>(relaxed = true).also { engine ->
        every { engine.eventSystem } returns events
        every { engine.sceneManager } returns sceneManager
        every { engine.serializer } returns serializer
        every { engine.logger } returns logger
        every { engine.jobSystem.isMainThread() } returns true
    }
    private val projects = ProjectManager(engine)
    private val settings = EditorSettingsManager(serializer, events, mockk(relaxed = true), mockk(relaxed = true), File(dir, "editor.settings"))
    private val executor = WorkerStepExecutor()
    private val loading = LoadingRunner(events, executor)
    private val loadingEvents = mutableListOf<LoadingEvent>()
    private val openedOnThreads = mutableListOf<String>()
    private val toasts = mutableListOf<String>()
    private val errors = mutableListOf<EditorError>()

    init {
        UndoRedoManager(events, mockk(relaxed = true)).let { undo ->
            val session = com.pafoid.skate.editor.operations.EditorSession(engine, projects, undo)
            session.toast = { message -> toasts += message }
            ProjectLifecycle(engine, projects, settings, mockk(relaxed = true), loading, session = session)
                .also { it.start() }
        }
        events.subscribe<LoadingEvent.Started> { loadingEvents += it }
        events.subscribe<LoadingEvent.Progressed> { loadingEvents += it }
        events.subscribe<LoadingEvent.Finished> { loadingEvents += it }
        events.subscribe<ProjectEvent.Opened> { openedOnThreads += Thread.currentThread().name }
        events.subscribe<EditorError> { errors += it }
    }

    @AfterEach
    fun cleanup() {
        EditorViews.reset()
        executor.shutdown()
        runCatching { dir.deleteRecursively() }
    }

    private fun createClosed(name: String): File {
        assertTrue(projects.createProject(name, dir).isSuccess)
        projects.closeProject()
        return File(dir, "$name/$name.skateproject").also { assertTrue(it.isFile) }
    }

    private fun steps() = loadingEvents.filterIsInstance<LoadingEvent.Progressed>().map { it.stepKey }

    private fun assertLoadedBehindTheScreen(name: String) {
        val started = loadingEvents.first()
        assertTrue(started is LoadingEvent.Started && started.showAtOnce, "the screen shows at once: $started")
        assertEquals(LoadingEvent.Finished, loadingEvents.last())
        assertEquals(listOf(WorkerStepExecutor.WORKER), readThreads.distinct(), "the project file is read off the UI thread")
        assertEquals(listOf(mainThread), openedOnThreads, "the scenes swap in on the main thread")
        assertEquals(name, projects.currentProject?.name)
        val fractions = loadingEvents.filterIsInstance<LoadingEvent.Progressed>().map { it.fraction }
        assertEquals(fractions.sorted(), fractions, "progress only moves forward")
        assertTrue(steps().containsAll(listOf("loading.step.read_project", "loading.step.decode_assets", "loading.step.close_project", "loading.step.open_scenes")), steps().toString())
    }

    @Test
    fun OpenProjectRequested_ReadsOffTheUiThread_AndPublishesProgressOverFrames() {
        val file = createClosed("Opened")
        readThreads.clear()

        EditorViews.project.open(file.absolutePath)

        assertNull(projects.currentProject, "publish returns at once: the UI thread is not blocked by the read")
        assertTrue(loadingEvents.first() is LoadingEvent.Started)
        executor.runAll()
        assertTrue(executor.frames > 2, "the load spans frames, so the screen redraws (${executor.frames})")
        assertLoadedBehindTheScreen("Opened")
        assertEquals(emptyList<EditorError>(), errors)
        assertEquals(emptyList<String>(), toasts)
    }

    @Test
    fun OpenAnotherProject_ClosesTheOpenOneInAStepOfItsOwn() {
        val other = createClosed("Other")
        assertTrue(projects.createProject("Current", dir).isSuccess)
        readThreads.clear()
        var closedInStep: String? = null
        events.subscribe<ProjectEvent.Closed> { closedInStep = (loadingEvents.lastOrNull() as? LoadingEvent.Progressed)?.stepKey }

        EditorViews.project.open(other.absolutePath)
        assertEquals("Current", projects.currentProject?.name, "the open project stays open while the other is read")
        executor.runAll()

        assertEquals("loading.step.close_project", closedInStep)
        assertLoadedBehindTheScreen("Other")
    }

    @Test
    fun StartupLastProject_LoadsBehindTheScreen_AndReportsTheResult() {
        val file = createClosed("Last")
        assertEquals(file.canonicalFile, settings.lastProjectFile()?.canonicalFile)
        readThreads.clear()
        val finished = mutableListOf<ProjectEvent.LoadLastProjectFinished>()
        events.subscribe<ProjectEvent.LoadLastProjectFinished> { finished += it }

        EditorViews.project.openAtStartup()
        assertNull(projects.currentProject)
        assertTrue(finished.isEmpty())
        executor.runAll()

        assertEquals(listOf(ProjectEvent.LoadLastProjectFinished(opened = true)), finished)
        assertLoadedBehindTheScreen("Last")
    }

    @Test
    fun OpenMissingFile_EndsTheScreen_AndKeepsTheOpenProject() {
        assertTrue(projects.createProject("Kept", dir).isSuccess)

        EditorViews.project.open(File(dir, "missing.skateproject").absolutePath)
        executor.runAll()

        assertEquals(LoadingEvent.Finished, loadingEvents.last())
        assertEquals("Kept", projects.currentProject?.name, "a failed read does not close the open project")
        assertNotNull(projects.lastError)
        val error = errors.single()
        assertEquals("error.open_project.title", error.titleKey)
        assertEquals(projects.lastError, error.detail, "the error dialog shows why")
        assertEquals(emptyList<String>(), toasts, "one report: the dialog, not also a toast")
    }

    @Test
    fun CreateProjectRequested_ExistingProject_ShowsTheReasonInTheErrorDialog_AndKeepsTheOpenProject() {
        assertTrue(projects.createProject("Kept", dir).isSuccess)

        EditorViews.project.create(NewProject("Kept", dir.absolutePath))
        executor.runAll()

        val error = errors.single()
        assertEquals("error.create_project.title", error.titleKey)
        assertTrue(error.detail.orEmpty().contains("already exists"), error.toString())
        assertEquals(emptyList<String>(), toasts, "one report: the dialog, not also a toast")
        assertEquals("Kept", projects.currentProject?.name)
    }

    @Test
    fun CloseProjectRequested_ClosesTheProject_AndShowsTheWizard() {
        assertTrue(projects.createProject("Closed", dir).isSuccess)
        val shown = RecordingWindows.install().shown

        EditorViews.project.closeProject()

        assertNull(projects.currentProject)
        assertEquals(listOf("window.project_wizard"), shown)
    }

    @Test
    fun ScreenState_ShowAtOnce_SkipsTheShowDelay() {
        val state = LoadingScreenState(showDelayMs = 200)
        state.apply(LoadingEvent.Started("loading.open_project.title", showAtOnce = true), nowMs = 1_000)
        assertTrue(state.isVisible(1_000))
        state.apply(LoadingEvent.Started("loading.open_scene.title"), nowMs = 2_000)
        assertFalse(state.isVisible(2_100))
        assertTrue(state.isVisible(2_200))
    }
}
