package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.commands.project.CreateProjectCommand
import com.pafoid.skate.editor.loading.LoadingRunner
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.project.NewProject
import com.pafoid.skate.editor.project.ProjectLifecycle
import com.pafoid.skate.editor.project.ProjectWizard
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.handlers.InlineSteps
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.templates.NewProjectSettings
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class EngineDefaultsChoiceTest {
    @AfterEach
    fun resetViews() = EditorViews.reset()

    // Not @TempDir: copied assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir: File = kotlin.io.path.createTempDirectory("skate-defaults-choice").toFile()

    private val serializer = Serializer()
    private val events = EventSystem()
    private val sceneManager = SceneManager(mockk(relaxed = true), events, serializer, mockk(relaxed = true), mockk(relaxed = true))
    private val engine = mockk<Engine>(relaxed = true).also { engine ->
        every { engine.eventSystem } returns events
        every { engine.sceneManager } returns sceneManager
        every { engine.serializer } returns serializer
        every { engine.jobSystem.isMainThread() } returns true
    }
    private val projects = ProjectManager(engine)
    private val settings = EditorSettingsManager(serializer, events, mockk(relaxed = true), mockk(relaxed = true), File(dir, "editor.settings"))

    init {
        UndoRedoManager(events, mockk(relaxed = true)).let { undo ->
            val session = EditorSession(engine, projects, undo)
            ProjectLifecycle(
                engine, projects, settings, mockk(relaxed = true),
                LoadingRunner(events, InlineSteps), session = session).also { it.start() }
        }
    }

    @AfterEach
    fun cleanup() {
        projects.closeProject()
        runCatching { dir.deleteRecursively() }
    }

    private fun create(name: String, copy: Boolean): File {
        EditorViews.project.create(NewProject(name, dir.absolutePath, NewProjectSettings(copyEngineDefaults = copy)))
        projects.closeProject()
        return File(dir, name)
    }

    private fun file(project: File, reference: String) = File(project, "Assets/" + EngineDefaults.logicalPath(reference))

    private fun projectJson(project: File): JsonObject =
        Json.parseToJsonElement(File(project, "${project.name}.skateproject").readText()).jsonObject

    @Test
    fun TheWizard_CopiesByDefault() {
        assertTrue(ProjectWizard().copyEngineDefaults)
        assertTrue(NewProject("P", "x").settings.copyEngineDefaults)
    }

    @Test
    fun Copy_PutsTheWholeCatalogInTheProject() {
        val project = create("Copied", copy = true)
        val missing = EngineDefaults.CATALOG.filterNot { file(project, it).isFile }
        assertEquals(emptyList<String>(), missing)
    }

    @Test
    fun Reference_CopiesOnlyTheAlwaysCopiedDefaults() {
        val project = create("Referenced", copy = false)
        assertFalse(file(project, EngineDefaults.Models.JAMES).exists(), "no models")
        assertFalse(file(project, EngineDefaults.Textures.METAL).exists(), "no textures")
        assertFalse(file(project, EngineDefaults.Sounds.MUSIC).exists(), "no sounds")
        val missing = EngineDefaults.ALWAYS_COPIED.filterNot { file(project, it).isFile }
        assertEquals(emptyList<String>(), missing, "basic shaders and skater configs are always copied")
    }

    @Test
    fun TheChoice_IsNotStoredInTheProject() {
        val copied = projectJson(create("A", copy = true))
        val referenced = projectJson(create("B", copy = false))
        assertEquals(copied.keys, referenced.keys, "both modes save the same project fields")
        val suspicious = copied.keys.filter { it.contains("copy", ignoreCase = true) || it.contains("engineDefault", ignoreCase = true) }
        assertEquals(emptyList<String>(), suspicious)
    }

    @Test
    fun TheCommand_HonoursTheChoice_WhenItPreparesTheFolderItself() {
        val retry = NewProject("Retry", dir.absolutePath, NewProjectSettings(copyEngineDefaults = false))
        val command = CreateProjectCommand(retry, projects)
        command.execute()
        assertTrue(command.wasSuccessful(), command.getFailureReason())
        assertFalse(file(File(dir, "Retry"), EngineDefaults.Models.JAMES).exists())
    }
}
