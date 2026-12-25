package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.settings.EditorSettings
import com.pafoid.skate.editor.systems.CloseGuard
import com.pafoid.skate.editor.systems.CloseTarget
import com.pafoid.skate.editor.systems.SceneAutosave
import com.pafoid.skate.editor.systems.UnsavedAssetRegistry
import com.pafoid.skate.editor.systems.UnsavedScenes
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class SceneListSavedTest {
    private val dir = createTempDirectory("skate-scene-list").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = EmptyTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        File(ProjectCreator(Serializer()).create("List", dir, settings, prefabs).getOrThrow().projectPath).absoluteFile
    }
    private val session = headlessEditorSession(projectFile)
    private val scenes = session.engine.sceneManager
    private val first = session.scenes.single()

    @AfterEach
    fun cleanup() {
        session.close()
        dir.deleteRecursively()
    }

    private fun <A> ok(op: Operation<A>, args: A) = session.run(op, args).let {
        assertTrue(it is OpResult.Ok, "${op.id}: $it")
    }

    private fun create(name: String): Scene {
        ok(SceneOps.create, SceneOps.Create(name))
        return session.scene(name).apply {
            addChild(GameObject("In$name"))
            isDirty = true
        }
    }

    private fun save(scene: Scene) = ok(SaveOps.saveScene, SaveOps.SceneTarget(scene.name, scene))

    private fun reopened(): List<Scene> {
        session.projects.closeProject(saveDirtyScenes = false)
        assertTrue(session.projects.openProjectFile(projectFile))
        return session.scenes
    }

    private fun defaultScene() = File(session.project.defaultScene).name

    @Test
    fun ANewScene_IsInTheReopenedProject_HoweverItWasSaved() {
        save(create("ByHand"))

        create("BySaveAll")
        val guard = CloseGuard(
            UnsavedAssetRegistry().also {
                it.register(UnsavedScenes.source({ scenes.openScenes }, Scene::name, ::save))
            },
        )
        assertFalse(guard.request(CloseTarget.PROJECT) {})
        assertTrue(guard.saveAll())

        val autosaved = create("ByAutosave")
        var now = 0L
        val settings = EditorSettings(autoSaveEnabled = true, autorSaveIntervalMinutes = 1)
        val autosave =
            SceneAutosave(session.engine, session.projects, session.undoRedo, { settings }, { false }, { now })
        autosave.update()
        now = 60_000L
        repeat(1_000) { if (autosaved.isDirty) autosave.update() }
        assertFalse(autosaved.isDirty)

        val open = reopened()
        assertEquals(listOf(first.name, "ByHand", "BySaveAll", "ByAutosave"), open.map { it.name })
        open.drop(1).forEach { scene -> assertTrue(scene.children.any { it.name == "In${scene.name}" }, scene.name) }
        assertEquals("${first.name}.scene", defaultScene())
    }

    @Test
    fun ARenamedOnlyScene_StaysTheDefaultScene_AndATestScene() {
        ok(ProjectSettingsOps.setSceneTest, ProjectSettingsOps.SetSceneTest(first.name, true))
        ok(SceneOps.rename, SceneOps.Rename(first.name, "Level", first))

        assertEquals(listOf("Level"), reopened().map { it.name })
        assertEquals("Level.scene", defaultScene())
        assertEquals(listOf("${ProjectLayout.SCENES_DIR}/Level.scene"), session.project.testScenes)
    }

    @Test
    fun ADeletedScene_IsNotInTheReopenedProject() {
        val second = create("Second")
        save(second)
        ok(SceneOps.delete, SceneOps.Delete(first.name, first))

        assertEquals(listOf("Second"), reopened().map { it.name })
        assertEquals("Second.scene", defaultScene())
    }

    @Test
    fun UndoingARename_KeepsASceneMadeSince_AndAClosedScenesFile() {
        ok(SceneOps.rename, SceneOps.Rename(first.name, "Level", first))
        save(create("Second"))
        assertTrue(session.undo())
        assertEquals(listOf("MainScene.scene", "Second.scene"), session.project.scenesPath.map { File(it).name })

        assertTrue(session.redo())
        scenes.closeScene(first)
        session.undo()
        assertEquals(listOf("Level", "Second"), reopened().map { it.name })
    }

    @Test
    fun UndoingAddScene_KeepsAScene_MadeSince() {
        scenes.flushSaves()
        val added = File(first.sourceFile.orFail().parentFile, "Added.scene")
        first.sourceFile.orFail().copyTo(added)
        ok(ProjectSettingsOps.addScene, ProjectSettingsOps.AddScene("Added", test = true))
        create("Second")
        assertTrue(session.undo())

        assertEquals(listOf("MainScene.scene", "Second.scene"), session.project.scenesPath.map { File(it).name })
        assertEquals(emptyList<String>(), session.project.testScenes)
        assertTrue(session.redo())
        assertEquals(
            listOf("MainScene.scene", "Second.scene", "Added.scene"),
            session.project.scenesPath.map { File(it).name },
        )
        assertEquals(listOf("${ProjectLayout.SCENES_DIR}/Added.scene"), session.project.testScenes)
    }

    @Test
    fun TheSceneList_IsWrittenWithoutTheOtherUnsavedProjectChanges() {
        val name = session.project.name
        session.project.name = "NotSavedYet"
        create("Second")

        reopened()
        assertEquals(name, session.project.name)
        assertEquals(2, session.project.scenesPath.size)
    }

    @Test
    fun AProjectFileThatCannotBeUpdated_LeavesTheProjectUnsaved() {
        projectFile.writeText("<<<<<<< not a project")
        create("Second")
        assertTrue(session.projects.isProjectDirty)

        assertTrue(session.projects.saveProject())
        assertEquals(2, session.projects.prepareProject(projectFile).orFail().project.scenesPath.size)
    }
}
