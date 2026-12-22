package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.InputSettingsOps
import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.vcs.VcsAuthor
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.input.ActionOrigin
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.project.Project
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProjectInputActionsTest {
    private val dir: File = Files.createTempDirectory("skate-actions").toFile()
    private val prefabs = mockk<PrefabsGenerator>(relaxed = true).also {
        every { it.spawnDefaultsSync() } answers { listOf(GameObject("Skater"), GameObject("Skateboard")) }
        every { it.spawn(any(), any(), any()) } answers { GameObject("Prop") }
        every { it.referencesOnly() } returns it
    }

    @AfterTest
    fun cleanUp() { runCatching { dir.deleteRecursively() } }

    private fun create(template: String): Pair<File, Project> {
        ProjectCreator(Serializer(), author = { VcsAuthor("Test", "test@example.com") })
            .create("Game", dir, NewProjectSettings(template, copyEngineDefaults = false, versionControl = false), prefabs).getOrThrow()
        val projectDir = File(dir, "Game")
        val read = ProjectFileReader.read(Serializer(AssetPaths().apply { projectRoot = projectDir }), File(projectDir, "Game.skateproject"))
        return projectDir to read
    }

    @Test
    fun newProjects_HaveAnActionsAsset_SavedInTheProjectFile() {
        // Skate's own actions are code-defined: its file holds only the instructions toggle
        val expected = mapOf(EmptyTemplate.ID to ProjectActionSet(), SkateGameTemplate.ID to ProjectActionSet(actions = listOf(Instructions.TOGGLE)))
        for ((template, actions) in expected) {
            val (projectDir, project) = create(template)
            assertEquals(ProjectActionSet.DEFAULT_PATH, project.gameplaySettings.inputMappings.actionsPath, template)
            val file = File(projectDir, ProjectActionSet.DEFAULT_PATH)
            assertTrue(file.isFile, template)
            assertEquals(actions, ProjectActionSet.fromJson(file.readText()), template)
            dir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    @Test
    fun aTemplateWithInputActions_WritesThem_AndTheProjectPointsAtThem() {
        // Big Island and Parkour build their scenes from real prefabs, which this test mocks
        for (template in listOf(MarbleRunTemplate, TetrisTemplate, RacingTemplate)) {
            val (projectDir, project) = create(template.id)
            assertEquals(ProjectActionSet.DEFAULT_PATH, project.gameplaySettings.inputMappings.actionsPath, template.id)
            val expected = template.instructions!!.withToggle(template.inputActions!!)
            assertEquals(expected, ProjectActionSet.fromJson(File(projectDir, ProjectActionSet.DEFAULT_PATH).readText()), template.id)
            dir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    @Test
    fun aNewProject_OpensItsAsset_InKeyBindings_AndANewActionIsWrittenThere() {
        val (projectDir, project) = create(EmptyTemplate.ID)
        val warnings = ArrayList<String>()
        val input = InputSystem(mockk(relaxed = true), EventSystem(), readText = { File(projectDir, it).takeIf(File::isFile)?.readText() }, warn = { warnings += it })
            .also { it.init(Scene("Main")) }
        // What opening the project does
        input.mappings = project.gameplaySettings.inputMappings
        assertFalse(input.projectActions.loadPending, "the asset is there")
        assertEquals(ProjectActionSet(), input.projectActions.current)
        assertEquals(emptyList(), warnings)

        val events = EventSystem()
        val logger = LoggerService().apply { consoleSink = { _, _ -> } }
        val projects = mockk<ProjectManager>(relaxed = true).also {
            every { it.currentProject } returns project
            every { it.getProjectDirectory() } returns projectDir
        }
        val target = InputSettingsOps.InputTarget(input.actionMap, input.projectActions)
        val after = ProjectActionSet(actions = listOf(ProjectAction("jump", "Jump")))
        val edit = InputSettingsOps.ProjectActionsEdit(after, "command.project_actions.add", listOf("jump"), target)
        val session = EditorSession(mockk(relaxed = true), projects, UndoRedoManager(events, logger))
        session.run(InputSettingsOps.editProjectActions, edit)

        assertEquals(ActionOrigin.PROJECT, input.actionMap.definition("jump")?.origin)
        val saved = ProjectActionSet.fromJson(File(projectDir, ProjectActionSet.DEFAULT_PATH).readText())
        assertEquals(listOf("jump"), saved.actions.map { it.id })
        verify(exactly = 0) { projects.saveProject() } // the path was already set: the project file does not change
    }

    private fun project(name: String) = Project(name = name, projectPath = "$name.skateproject", defaultScene = "", scenesPath = emptyList())

    @Test
    fun aTemplatesOwnActions_AreKept() {
        val projectDir = File(dir, "Own").also { it.mkdirs() }
        val custom = File(projectDir, "Assets/Data/custom.actions.json").apply { parentFile.mkdirs(); writeText("{\"actions\":[{\"id\":\"fire\"}]}") }
        val project = project("Own").apply { gameplaySettings.inputMappings.actionsPath = "Assets/Data/custom.actions.json" }
        ProjectCreator.ensureInputActions(projectDir, project)
        assertEquals("Assets/Data/custom.actions.json", project.gameplaySettings.inputMappings.actionsPath)
        assertTrue(custom.readText().contains("fire"))
        assertFalse(File(projectDir, ProjectActionSet.DEFAULT_PATH).exists())

        val defaultFile = File(projectDir, ProjectActionSet.DEFAULT_PATH).apply { writeText("{\"actions\":[{\"id\":\"dash\"}]}") }
        val other = project("Other")
        ProjectCreator.ensureInputActions(projectDir, other)
        assertEquals(ProjectActionSet.DEFAULT_PATH, other.gameplaySettings.inputMappings.actionsPath)
        assertTrue(defaultFile.readText().contains("dash"))
    }
}
