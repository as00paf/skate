package com.pafoid.skate.editor.project

import com.pafoid.skate.editor.events.LoadingEvent
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.SaveOps
import com.pafoid.skate.editor.systems.CloseGuard
import com.pafoid.skate.editor.systems.CloseTarget
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.systems.UnsavedAssetRegistry
import com.pafoid.skate.editor.systems.UnsavedScenes
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.JobSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.utils.ExportFailure
import com.pafoid.skate.engine.utils.ExportOptions
import com.pafoid.skate.engine.utils.ExportResult
import com.pafoid.skate.engine.utils.ExportTarget
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

class ExportUnsavedChangesTest {
    private val dir: File = kotlin.io.path.createTempDirectory("skate-export-unsaved").toFile()
    private val output = File(dir, "Export")
    private val logger = LoggerService().also { it.consoleSink = { _, _ -> } }
    private val serializer = Serializer()
    private val events = EventSystem(logger)
    private val jobs = JobSystem(logger = logger)
    private val assets = AssetsManager(serializer, logger, referenceOnly = true)
    private val scenes = SceneManager(assets, events, serializer, mockk(relaxed = true), logger)
        .also { manager -> manager.mainThreadPoster = { block -> jobs.runOnMain { block() } } }
    private val engine = mockk<Engine>(relaxed = true).also {
        every { it.sceneManager } returns scenes
        every { it.serializer } returns serializer
        every { it.eventSystem } returns events
        every { it.logger } returns logger
        every { it.jobSystem } returns jobs
    }
    private val projects = ProjectManager(engine, engineAssetCopier = SharedEngineDefaults.copier())
    private val session = EditorSession(engine, projects, UndoRedoManager(events, logger))
    private val guard = CloseGuard(
        UnsavedAssetRegistry().also { registry ->
            registry.register(
                UnsavedScenes.source({ scenes.openScenes }, Scene::name) {
                    session.run(SaveOps.saveScene, SaveOps.SceneTarget(it.name, it))
                },
            )
        },
    )
    private val scenesDir get() = File(projects.getProjectDirectory().orFail(), ProjectLayout.SCENES_DIR)
    private lateinit var main: Scene
    private lateinit var second: Scene
    private var started = 0
    private var result: ExportResult? = null

    @BeforeEach
    fun openTwoScenesWithUnsavedObjects() {
        val settings = NewProjectSettings(template = EmptyTemplate.ID, copyEngineDefaults = false)
        assertTrue(projects.createProject("Unsaved", dir, settings).isSuccess)
        main = scenes.openScenes.first()
        second = Scene("Second")
        scenes.openScenes += second
        scenes.saveScene(second, scenesDir.path)
        scenes.flushSaves()
        main.addChild(GameObject("OnlyInMainTab"))
        second.addChild(GameObject("OnlyInSecondTab"))
        main.isDirty = true
        second.isDirty = true
        ProjectLifecycle(
            engine, projects, mockk<EditorSettingsManager>(relaxed = true), mockk(relaxed = true),
            closeGuard = guard, session = session,
        ).start()
        events.subscribe<ProjectEvent.ExportStarted> { started++ }
        events.subscribe<ProjectEvent.ExportFinished> { result = it.result }
    }

    @AfterEach
    fun cleanup() {
        EditorViews.reset()
        jobs.destroy()
        dir.deleteRecursively()
    }

    private fun export() = EditorViews.project.export(
        ExportOptions(ExportTarget.PACK_ONLY, compress = false, outputDir = output.path),
    )

    private fun awaitResult(): ExportResult {
        val deadline = System.nanoTime() + TIMEOUT_NANOS
        while (result == null && System.nanoTime() < deadline) {
            jobs.update()
            Thread.sleep(5)
        }
        return result.orFail()
    }

    private fun packed(): String = File(output, "game.bin").readText(Charsets.ISO_8859_1)

    @Test
    fun Export_AsksFirstAndSavesEveryChangedTab() {
        export()
        assertEquals(CloseTarget.EXPORT, guard.pending)
        assertEquals(setOf(main.name, "Second"), guard.unsaved().map { it.name }.toSet())
        guard.cancel()
        assertEquals(0, started, "Cancel exports nothing")

        export()
        assertTrue(guard.saveAll())
        val exported = awaitResult()
        assertTrue(exported.success, "$exported")
        assertTrue("OnlyInMainTab" in packed() && "OnlyInSecondTab" in packed())
    }

    @Test
    fun Export_WithoutTheChanges_KeepsThemUnsavedInTheEditor() {
        export()
        guard.discard()
        val exported = awaitResult()
        assertTrue(exported.success, "$exported")
        assertFalse("OnlyInMainTab" in packed() || "OnlyInSecondTab" in packed())
        assertTrue(main.isDirty && second.isDirty)
    }

    @Test
    fun Export_Cancelled_FreesTheEditorAtOnceAndAnotherExportWorks() {
        var loading = false
        var cancelled = false
        events.subscribe<LoadingEvent.Started> { loading = true }
        events.subscribe<LoadingEvent.Finished> { loading = false }
        events.subscribe<ProjectEvent.ExportProgressed> {
            if (!cancelled) {
                cancelled = true
                EditorViews.project.cancelExport()
                assertFalse(loading)
            }
        }
        export()
        guard.discard()
        assertTrue(loading)
        assertEquals(ExportFailure.CANCELLED, awaitResult().failure)
        assertFalse(File(output, "game.bin").exists())

        result = null
        export()
        guard.discard()
        assertTrue(awaitResult().success)
    }

    @Test
    fun Export_StopsWhenASceneFileCannotBeWritten() {
        val file = File(scenesDir, "Second.scene")
        assertTrue(file.delete())
        File(file, "blocker").mkdirs()

        export()
        guard.saveAll()
        assertEquals(ExportFailure.SAVE_FAILED, awaitResult().failure)
        assertTrue(second.isDirty)
        assertFalse(File(output, "game.bin").exists())
        assertNull(guard.pending)
    }

    private companion object {
        const val TIMEOUT_NANOS = 120_000_000_000L
    }
}
