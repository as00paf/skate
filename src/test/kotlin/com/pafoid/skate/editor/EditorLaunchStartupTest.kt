package com.pafoid.skate.editor

import com.pafoid.skate.editor.loading.LoadingRunner
import com.pafoid.skate.editor.loading.WorkerStepExecutor
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.project.ProjectLifecycle
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.PlayMode
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.PlayControls
import com.pafoid.skate.editor.ui.actions.PlayRequest
import com.pafoid.skate.editor.ui.actions.ProjectControls
import com.pafoid.skate.editor.ui.handlers.PlayModeHandler
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.events.EngineAction
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.templates.pathEchoAssets
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** The launch path on the editor's real project handler: open, scene switch, Play; recent and last project untouched. */
class EditorLaunchStartupTest {
    // Not @TempDir: copied bundled assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir: File = kotlin.io.path.createTempDirectory("skate-editor-launch").toFile()

    private val serializer = Serializer()
    private val events = EventSystem()
    private val sceneManager =
        SceneManager(pathEchoAssets(), events, serializer, mockk(relaxed = true), mockk(relaxed = true))
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }
    private var playing = false
    private val engine = mockk<Engine>(relaxed = true).also { engine ->
        every { engine.eventSystem } returns events
        every { engine.sceneManager } returns sceneManager
        every { engine.serializer } returns serializer
        every { engine.logger } returns logger
        every { engine.jobSystem.isMainThread() } returns true
        every { engine.runtimePlaying } answers { playing }
        every { engine.paused } returns false
    }
    private val projects = ProjectManager(engine)
    private val settings = EditorSettingsManager(serializer, events, logger, mockk(relaxed = true), File(dir, "editor.settings"))
    private val executor = WorkerStepExecutor()
    private val undo = UndoRedoManager(events, logger)
    private val playMode = PlayModeHandler(engine, undo).also { it.init() }
    private val handedInput = mutableListOf<InputTimeline>()
    private val startup = EditorLaunchStartup(events, settings, sceneManager, undo, logger) { timeline, onStarted ->
        handedInput += timeline
        playMode.playInputAtNextPlay(timeline, onStarted)
    }
    private val launchRequests = mutableListOf<File?>()
    private val sceneAtPlay = mutableListOf<String?>()

    init {
        val lifecycle = ProjectLifecycle(
            engine, projects, settings, mockk(relaxed = true), LoadingRunner(events, executor),
            session = EditorSession(engine, projects, undo),
        ).also { it.start() }
        EditorViews.project = object : ProjectControls by lifecycle {
            override fun openAtStartup(launchFile: File?) {
                launchRequests += launchFile
                lifecycle.openAtStartup(launchFile)
            }
        }
        events.subscribe<EngineAction.SetRuntimePlaying> { playing = it.playing }
        EditorViews.play = object : PlayControls by playMode {
            override fun request(request: PlayRequest) {
                if (request == PlayRequest.Play) sceneAtPlay += sceneManager.currentScene?.name
                playMode.request(request)
            }
        }
    }

    @AfterEach
    fun cleanup() {
        EditorViews.reset()
        executor.shutdown()
        runCatching { dir.deleteRecursively() }
    }

    /** "Launched" (scenes: its template scene, then "Second"), then "Previous", both closed: Previous is the last project. */
    private fun createProjects(): File {
        assertTrue(projects.createProject("Launched", dir).isSuccess)
        val project = projects.currentProject!!
        val scenesDir = ProjectLayout.scenesDir(project.getProjectDirectory())
        sceneManager.createNewScene("Second", scenesDir.path)
        val withSecond = project.copy(scenesPath = project.scenesPath + File(scenesDir, "Second.scene").path)
        File(project.projectPath).writeText(serializer.encodeFile(FileKind.PROJECT, withSecond))
        projects.closeProject()
        assertTrue(projects.createProject("Previous", dir).isSuccess)
        projects.closeProject()
        return File(dir, "Launched/Launched.skateproject").also { assertTrue(it.isFile) }
    }

    private fun recent() = settings.editorSettings.recentProjects.map { File(it).canonicalFile }
    private fun launchLines() = logger.logs.map { it.message }.filter { it.startsWith(EditorLaunch.LOG_TAG) }

    @Test
    fun Start_ProjectSceneAndPlay_OpensTheProject_SwitchesTheScene_AndEntersPlay() {
        val file = createProjects()
        val recentBefore = recent()
        val lastClosedBefore = settings.editorSettings.lastClosedProjectPath
        var finished: Boolean? = null

        assertTrue(startup.start(EditorLaunch(project = file.path, scene = "Second", play = true)) { finished = it })
        executor.runAll()
        playMode.update() // the next frame runs the queued Play

        assertEquals(true, finished)
        assertEquals("Launched", projects.currentProject?.name)
        assertEquals("Second", sceneManager.currentScene?.name)
        assertEquals(listOf<String?>("Second"), sceneAtPlay, "Play is requested once, after the scene switch")
        assertEquals(PlayMode.PLAYING, playMode.controller.mode)
        assertEquals(recentBefore, recent(), "the launch project is not recorded as recent")
        assertEquals(File(dir, "Previous/Previous.skateproject").canonicalFile, settings.lastProjectFile()?.canonicalFile)

        playMode.controller.stop()
        projects.closeProject()
        assertEquals(lastClosedBefore, settings.editorSettings.lastClosedProjectPath, "closing it is not recorded either")
        assertTrue(launchLines().any { it.contains("project opened") }, launchLines().toString())
        assertTrue(launchLines().any { it.contains("scene active: Second") }, launchLines().toString())
        assertTrue(launchLines().any { it.contains("play requested") }, launchLines().toString())
    }

    @Test
    fun Start_ProjectFolder_FindsItsProjectFile() {
        val file = createProjects()

        assertTrue(startup.start(EditorLaunch(project = file.parentFile.path)))
        executor.runAll()

        assertEquals(file.canonicalFile, launchRequests.single()?.canonicalFile)
        assertEquals("Launched", projects.currentProject?.name)
        assertTrue(sceneAtPlay.isEmpty(), "no --play, no Play")
    }

    @Test
    fun Start_UnknownScene_KeepsTheDefaultScene_AndStillPlays() {
        val file = createProjects()

        startup.start(EditorLaunch(project = file.path, scene = "Nope", play = true))
        executor.runAll()

        assertEquals("Launched", projects.currentProject?.name)
        assertEquals(1, sceneAtPlay.size)
        assertTrue(launchLines().any { it.contains("scene 'Nope' not found") }, launchLines().toString())
    }

    @Test
    fun Start_MissingProject_ReturnsFalse_AndRequestsNothing() {
        assertFalse(startup.start(EditorLaunch(project = File(dir, "missing").path, play = true)))

        assertTrue(launchRequests.isEmpty())
        assertNull(settings.transientProjectFile)
        assertTrue(launchLines().any { it.contains("project not opened") }, launchLines().toString())
    }

    @Test
    fun Start_NoProject_ReturnsFalse_SoTheLastProjectOpensAsUsual() {
        assertFalse(startup.start(EditorLaunch(scene = "Park", play = true)))
        assertTrue(launchRequests.isEmpty())
    }

    @Test
    fun NormalOpen_AfterTheLaunchProjectCloses_IsRecordedAgain() {
        val file = createProjects()
        startup.start(EditorLaunch(project = file.path))
        executor.runAll()
        assertEquals("Launched", projects.currentProject?.name)

        // File > Open of another project closes the launch project, then reopening it is a normal open.
        EditorViews.project.open(File(dir, "Previous/Previous.skateproject").path)
        executor.runAll()
        assertNull(settings.transientProjectFile)
        EditorViews.project.open(file.path)
        executor.runAll()

        assertEquals("Launched", projects.currentProject?.name)
        assertEquals(file.canonicalFile, settings.lastProjectFile()?.canonicalFile)
    }

    @Test
    fun Start_WithInput_HandsTheTimelineToPlay_RelativeToTheProject() {
        val file = createProjects()
        File(file.parentFile, "jump.jsonl").writeText(
            "{\"t\": 0.5, \"action\": \"jump\", \"press\": true}\n" +
                "{\"t\": 0.8, \"action\": \"jump\", \"press\": false}\n",
        )

        startup.start(EditorLaunch(project = file.path, play = true, input = "jump.jsonl"))
        executor.runAll()
        playMode.update()

        assertEquals(2, handedInput.single().events.size)
        assertEquals(PlayMode.PLAYING, playMode.controller.mode)
        val lines = launchLines()
        assertTrue(lines.any { it.contains("input timeline: 2 events from jump.jsonl") }, lines.toString())
        playMode.controller.stop()
    }

    @Test
    fun Start_WithMissingInput_LogsIt_AndStillPlays() {
        val file = createProjects()

        startup.start(EditorLaunch(project = file.path, play = true, input = "nope.jsonl"))
        executor.runAll()
        playMode.update()

        assertTrue(handedInput.isEmpty())
        assertEquals(PlayMode.PLAYING, playMode.controller.mode)
        val lines = launchLines()
        val notPlayed = lines.any { it.contains("input timeline not played") && it.contains("nope.jsonl") }
        assertTrue(notPlayed, lines.toString())
        playMode.controller.stop()
    }
}
