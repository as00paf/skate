package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

/** A session's save writes only the scenes (and project file) it changed. */
class SessionSaveTest {
    // Not @TempDir: copied engine assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir = createTempDirectory("skate-session-save").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = EmptyTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val project = ProjectCreator(Serializer()).create("SaveProj", dir, settings, prefabs).getOrThrow()
        File(project.projectPath)
    }
    private val scenesDir = ProjectLayout.scenesDir(projectFile.parentFile)
    private val sessions = mutableListOf<EditorSession>()

    @AfterEach
    fun cleanup() {
        sessions.forEach { it.close() }
        runCatching { dir.deleteRecursively() }
    }

    private fun open(): EditorSession = headlessEditorSession(projectFile.parentFile).also { sessions += it }

    private fun ok(op: Operation<*>, args: String, on: EditorSession) {
        val result = op.invoke(on, Json.parseToJsonElement(args).jsonObject)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
    }

    private fun EditorSession.saveNow() {
        save()
        engine.sceneManager.flushSaves()
    }

    /** A project with two scenes on disk: the template's and `Second`. Returns the template scene's name. */
    private fun twoScenes(): String {
        val setup = open()
        val main = setup.scenes.first().name
        ok(SceneOps.create, """{"name":"Second"}""", setup)
        setup.saveNow()
        return main
    }

    private fun names(session: EditorSession, scene: String) = session.scene(scene).children.map { it.name }

    @Test
    fun TwoSessions_EditingDifferentScenes_KeepBothEdits() {
        val main = twoScenes()
        val level = open()
        val menu = open()
        ok(EntityOps.create, """{"scene":"$main","name":"InMain"}""", level)
        ok(EntityOps.create, """{"scene":"Second","name":"InSecond"}""", menu)

        level.saveNow()
        menu.saveNow()

        val next = open()
        assertTrue("InMain" in names(next, main), names(next, main).toString())
        assertTrue("InSecond" in names(next, "Second"), names(next, "Second").toString())
    }

    @Test
    fun Save_LeavesUnchangedScenesAndProjectFileAlone() {
        val main = twoScenes()
        val session = open()
        val second = File(scenesDir, "Second.scene")
        val projectText = projectFile.readText()
        // Another writer changes the files after the session read them: the session's save must not undo that.
        val secondText = second.readText() + "\n"
        second.writeText(secondText)
        projectFile.writeText(projectText + "\n")

        ok(EntityOps.create, """{"scene":"$main","name":"Edited"}""", session)
        assertEquals(listOf(main), session.changedScenes.map { it.name })
        session.saveNow()

        assertEquals(secondText, second.readText())
        assertEquals(projectText + "\n", projectFile.readText())
        assertTrue(session.changedScenes.isEmpty(), session.changedScenes.map { it.name }.toString())
    }

    @Test
    fun Save_WritesANewScene() {
        val session = open()
        ok(SceneOps.create, """{"name":"Fresh"}""", session)
        ok(EntityOps.create, """{"scene":"Fresh","name":"Thing"}""", session)
        session.saveNow()

        assertTrue("Thing" in names(open(), "Fresh"))
    }
}
