package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File
import kotlin.io.path.createTempDirectory

class SessionSaveTest {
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
        dir.walkTopDown().forEach { it.setWritable(true) }
        sessions.forEach { it.close() }
        runCatching { dir.deleteRecursively() }
    }

    private fun open(): EditorSession = headlessEditorSession(projectFile.parentFile).also { sessions += it }

    private fun ok(op: Operation<*>, args: String, on: EditorSession) {
        val result = op.invoke(on, Json.parseToJsonElement(args).jsonObject)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
    }

    private fun failure(op: Operation<*>, args: String, on: EditorSession): String {
        val result = op.invoke(on, Json.parseToJsonElement(args).jsonObject)
        return (result as? OpResult.Failed)?.message ?: error("${op.id} $args did not fail: $result")
    }

    private fun lock(file: File) = listOf(file, file.parentFile).forEach { it.setReadOnly() }

    private fun unlock(file: File) = listOf(file.parentFile, file).forEach { it.setWritable(true) }

    private fun assertNamesFileAndReason(file: File, message: String) {
        assertTrue(file.name in message, message)
        assertTrue("denied" in message, message)
    }

    private fun EditorSession.saveNow() {
        save()
        engine.sceneManager.flushSaves()
    }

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

    @Test
    fun SceneSave_ReadOnlyFile_FailsWithTheReason_AndCanBeSavedLater() {
        val session = open()
        val scene = session.scenes.first()
        val file = File(scenesDir, "${scene.name}.scene")
        val before = file.readText()
        ok(EntityOps.create, """{"scene":"${scene.name}","name":"Added"}""", session)
        lock(file)

        assertNamesFileAndReason(file, failure(SaveOps.saveScene, """{"scene":"${scene.name}"}""", session))
        assertTrue(scene.isDirty)
        assertFalse(session.engine.sceneManager.isWritingScenes)
        assertEquals(before, file.readText())
        assertNamesFileAndReason(file, assertThrows<OpFailure> { session.save() }.message.orEmpty())
        assertTrue(session.hasChanges)
        assertEquals(listOf(scene), session.changedScenes)

        unlock(file)
        ok(SaveOps.saveScene, """{"scene":"${scene.name}"}""", session)
        assertFalse(scene.isDirty)
        assertTrue("Added" in names(open(), scene.name))
    }

    @Test
    fun SceneSave_AfterAnotherSceneFailed_Succeeds() {
        val main = twoScenes()
        val session = open()
        val file = File(scenesDir, "$main.scene")
        ok(EntityOps.create, """{"scene":"$main","name":"Added"}""", session)
        lock(file)
        failure(SaveOps.saveScene, """{"scene":"$main"}""", session)
        scenesDir.setWritable(true)

        ok(SaveOps.saveScene, """{"scene":"Second"}""", session)
        assertEquals(listOf(main), session.changedScenes.map { it.name })
    }

    @Test
    fun DuplicateAsTest_ReadOnlyScene_FailsInsteadOfCopyingTheOldFile() {
        val session = open()
        val scene = session.scenes.first()
        val file = File(scenesDir, "${scene.name}.scene")
        lock(file)

        assertNamesFileAndReason(file, failure(SceneOps.duplicateAsTest, """{"scene":"${scene.name}"}""", session))
        assertFalse(File(scenesDir, "${scene.name}_Test.scene").exists())
    }

    @Test
    fun ProjectSave_ReadOnlyFile_FailsWithTheReason_AndStaysChanged() {
        val session = open()
        session.project.name = "Renamed"
        session.projects.isProjectDirty = true
        lock(projectFile)

        assertNamesFileAndReason(projectFile, failure(SaveOps.saveProject, "{}", session))
        assertTrue(session.hasChanges)

        unlock(projectFile)
        ok(SaveOps.saveProject, "{}", session)
        assertEquals("Renamed", open().project.name)
    }

    @Test
    fun Save_KeepsAStatsComponentAddedByOperation() {
        val session = open()
        val main = session.scenes.first().name
        val hero = """"scene":"$main","entity":"Hero""""
        ok(EntityOps.create, """{"scene":"$main","name":"Hero"}""", session)
        ok(ComponentOps.add, """{$hero,"type":"StatsComponent"}""", session)
        ok(StatsOps.set, """{$hero,"stat":"health","base":80,"min":0,"max":100}""", session)
        val stats = requireNotNull(session.entity(session.scene(main), "Hero").getComponent<StatsComponent>())
        assertEquals(80f, stats.set.value("health"))
        val lines = """["health=80:0:100","armor=health*0.5"]"""
        ok(ComponentOps.set, """{$hero,"component":"StatsComponent","fields":{"stats":$lines}}""", session)
        assertEquals(40f, stats.set.value("armor"))
        session.saveNow()

        val next = open()
        val saved = requireNotNull(next.entity(next.scene(main), "Hero").getComponent<StatsComponent>())
        assertEquals(listOf("health=80:0:100", "armor=health*0.5"), saved.stats.toList())
        assertEquals(40f, saved.set.value("armor"))
    }

    @Test
    fun Save_WithANewScript_SavesTheGuidOfItsSidecar() {
        val session = open()
        val scene = session.scenes.first()
        val script = ScriptComponent()
        scene.addChild(GameObject("Scripted").apply { addComponent(script) })
        val sceneFile = File(scenesDir, "${scene.name}.scene")
        val lost = (0 until 300).filter { i ->
            val file = File(projectFile.parentFile, "Assets/Scripts/s$i.lua")
            file.parentFile.mkdirs()
            file.writeText("")
            script.path = file.path
            scene.isDirty = true
            session.saveNow()
            val sidecar = requireNotNull(AssetMeta.read(file)) { "no .meta for $file" }
            sidecar.guid.value !in sceneFile.readText()
        }
        assertEquals(emptyList<Int>(), lost, "saves whose scene names a GUID no file has")
    }

    @Test
    fun AnOpenedSessionThatChangesNothing_WritesNoFile() {
        val main = twoScenes()
        val session = open()
        val files = listOf(projectFile, File(scenesDir, "$main.scene"), File(scenesDir, "Second.scene"))
        val before = files.map { it.readText() + "\n" }
        files.zip(before).forEach { (file, text) -> file.writeText(text) }

        assertTrue(session.changedScenes.isEmpty(), session.changedScenes.map { it.name }.toString())
        session.saveNow()

        assertEquals(before, files.map { it.readText() })
    }

    @Test
    fun TheEditorsSession_RunsACommandWithoutReadingScenes() {
        val engine = mockk<Engine>()
        val undo = mockk<UndoRedoManager>(relaxed = true)
        every { undo.getUndoCount() } returns 0
        val session = EditorSession(engine, mockk(relaxed = true), undo)
        val command = mockk<Command>(relaxed = true) { every { wasSuccessful() } returns true }

        session.execute(command)

        verify { undo.executeCommand(command) }
    }
}
