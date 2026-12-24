package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.loading.LoadingRunner
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.ProjectSettingsOps
import com.pafoid.skate.editor.project.NewProject
import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.editor.project.ProjectLifecycle
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.handlers.InlineSteps
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.render.rhi.GraphicsBackend
import com.pafoid.skate.templates.NewProjectSettings
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class GraphicsBackendSettingTest {
    @AfterEach
    fun resetViews() = EditorViews.reset()

    // Not @TempDir: copied bundled assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir: File = kotlin.io.path.createTempDirectory("skate-backend").toFile()

    private val serializer = Serializer()
    private val events = EventSystem()
    private val sceneManager = SceneManager(mockk(relaxed = true), events, serializer, mockk(relaxed = true), mockk(relaxed = true))
    private val engine = mockk<Engine>(relaxed = true).also { engine ->
        every { engine.eventSystem } returns events
        every { engine.sceneManager } returns sceneManager
        every { engine.serializer } returns serializer
        every { engine.jobSystem.isMainThread() } returns true // handlers run their main-thread work inline
    }
    private val projects = ProjectManager(engine)
    private val settings = EditorSettingsManager(serializer, events, mockk(relaxed = true), mockk(relaxed = true), File(dir, "editor.settings"))
    private val undo = UndoRedoManager(events, mockk(relaxed = true))

    init {
        // Loading steps run inline, so a create request has finished when publish returns.
        val session = EditorSession(engine, projects, undo)
        ProjectLifecycle(
            engine, projects, settings, mockk(relaxed = true),
            LoadingRunner(events, InlineSteps), session = session).also { it.start() }
    }

    @AfterEach
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun create(backend: GraphicsBackend? = null): File {
        val settings = NewProjectSettings(graphicsBackend = backend ?: GraphicsBackend.DEFAULT)
        val event = NewProject("P", dir.absolutePath, settings)
        EditorViews.project.create(event)
        return File(dir, "P/P.skateproject")
    }

    private fun savedBackend(file: File) = ProjectFileReader.read(serializer, file).graphicsBackend

    @Test
    fun NewProject_WithVulkan_IsSavedWithIt() {
        val file = create(GraphicsBackend.VULKAN)
        assertEquals(GraphicsBackend.VULKAN, projects.currentProject?.graphicsBackend)
        assertEquals(GraphicsBackend.VULKAN, savedBackend(file))
    }

    @Test
    fun ProjectSettings_ChangeIsUndoable_AndSaved() {
        val file = create()
        EditorViews.project.edit(ProjectSettingsOps.setGraphicsBackend, GraphicsBackend.VULKAN)
        assertEquals(GraphicsBackend.VULKAN, projects.currentProject?.graphicsBackend)

        undo.undo()
        assertEquals(GraphicsBackend.OPENGL, projects.currentProject?.graphicsBackend)
        undo.redo()
        assertEquals(GraphicsBackend.VULKAN, projects.currentProject?.graphicsBackend)

        EditorViews.project.save() // OK / Apply in Project Settings
        projects.closeProject()
        assertTrue(projects.openProjectFile(file))
        assertEquals(GraphicsBackend.VULKAN, projects.currentProject?.graphicsBackend)
    }

    @Test
    fun PickingTheSameBackend_AddsNothingToTheHistory() {
        create()
        val before = undo.getUndoCount()
        EditorViews.project.edit(ProjectSettingsOps.setGraphicsBackend, GraphicsBackend.OPENGL)
        assertEquals(before, undo.getUndoCount())
    }
}
