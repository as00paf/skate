package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.post.PostProcessProfile
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.lang.ref.WeakReference

class ProjectPostProcessWiringTest {
    private val dir: File = kotlin.io.path.createTempDirectory("skate-pp").toFile()
    private val serializer = Serializer()
    private val events = EventSystem()
    private val sceneManager = SceneManager(mockk(relaxed = true), events, serializer, mockk(relaxed = true), mockk(relaxed = true))
    private val engine = mockk<Engine>(relaxed = true).also {
        every { it.eventSystem } returns events
        every { it.sceneManager } returns sceneManager
        every { it.serializer } returns serializer
        every { it.prefabsGenerator.spawnDefaultsSync() } answers { listOf(GameObject("Player")) }
        every { it.prefabsGenerator.spawn(any(), any(), any()) } answers { GameObject("Prop") }
        every { it.prefabsGenerator.referencesOnly() } returns it.prefabsGenerator
    }
    private val config = PostProcessConfig()
    private val projects = ProjectManager(engine, config)
    private val tuned = PostProcessProfile(bloomIntensity = 0.4f, ssaoEnabled = true, fxaaEnabled = false)

    @AfterEach
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    @Test
    fun OpeningAProject_LoadsItsDefaults_WithoutMarkingItUnsaved() {
        val project = projects.createProject("P", dir).getOrThrow()
        projects.closeProject()
        project.postProcess = tuned

        assertTrue(projects.openProject(project))

        assertEquals(tuned, config.projectDefaults)
        assertFalse(projects.isProjectDirty, "loading the defaults is not an edit")
    }

    @Test
    fun AnEdit_GoesBackIntoTheProject_MarksItUnsaved_AndSavingWritesIt() {
        val project = projects.createProject("P", dir).getOrThrow()
        assertFalse(projects.isProjectDirty)

        config.projectDefaults = tuned

        assertEquals(tuned, project.postProcess)
        assertTrue(projects.isProjectDirty)
        assertTrue(projects.saveProject())
        assertFalse(projects.isProjectDirty)
        val reread = ProjectFileReader.readOrNull(serializer, File(project.projectPath))
        assertEquals(tuned, reread?.postProcess, "the defaults are in the project file")
    }

    @Test
    fun DestroyedEngine_WithAProjectManagerOnTheSharedConfig_CanBeCollected() {
        val engine = destroyedEngineWithProjects()
        repeat(50) {
            if (engine.get() != null) {
                System.gc()
                Thread.sleep(20)
            }
        }
        assertNull(engine.get(), "the shared post-processing config still reaches the destroyed engine")
    }

    private fun destroyedEngineWithProjects(): WeakReference<Engine> {
        val engine = Engine()
        ProjectManager(engine)
        engine.destroy()
        return WeakReference(engine)
    }

    @Test
    fun Undo_BackToTheSavedValue_StillWritesTheProject() {
        val project = projects.createProject("P", dir).getOrThrow()
        val saved = project.postProcess
        config.projectDefaults = tuned
        config.projectDefaults = saved
        assertEquals(saved, project.postProcess)
    }

    @Test
    fun Closing_ResetsTheConfig_AndLeavesTheProjectAsItWas() {
        val project = projects.createProject("P", dir).getOrThrow()
        config.projectDefaults = tuned

        projects.closeProject()

        assertEquals(PostProcessProfile(), config.projectDefaults, "no project: engine defaults")
        assertEquals(tuned, project.postProcess, "the reset is not written into the closed project")
        assertFalse(projects.isProjectDirty)
    }

    @Test
    fun AProjectFileWithoutPostProcess_LoadsTheDefaults() {
        val project = projects.createProject("P", dir).getOrThrow()
        config.projectDefaults = tuned
        projects.saveProject()
        val file = File(project.projectPath)
        val tree = kotlinx.serialization.json.Json.parseToJsonElement(file.readText())
        assertTrue(tree.toString().contains("\"postProcess\""), "a saved project has the field")
        file.writeText(withoutKey(tree, "postProcess").toString())

        assertEquals(PostProcessProfile(), ProjectFileReader.readOrNull(serializer, file)?.postProcess)
    }

    private fun withoutKey(e: kotlinx.serialization.json.JsonElement, key: String): kotlinx.serialization.json.JsonElement = when (e) {
        is kotlinx.serialization.json.JsonObject -> kotlinx.serialization.json.JsonObject(e.filterKeys { it != key }.mapValues { withoutKey(it.value, key) })
        is kotlinx.serialization.json.JsonArray -> kotlinx.serialization.json.JsonArray(e.map { withoutKey(it, key) })
        else -> e
    }

    @Test
    fun UnsavedProject_IsListedWhileDirty() {
        projects.createProject("P", dir).getOrThrow()
        var saves = 0
        val source = UnsavedProject.source({ projects.currentProject?.name }, { projects.isProjectDirty }, { saves++ }, { projects.isProjectDirty = false })
        assertEquals(emptyList<UnsavedAsset>(), source())

        config.projectDefaults = tuned
        val entry = source().single()
        assertEquals(UnsavedKind.PROJECT, entry.kind)
        assertEquals("P", entry.name)
        entry.save()
        assertEquals(1, saves)
        entry.discard()
        assertEquals(emptyList<UnsavedAsset>(), source())
    }
}
