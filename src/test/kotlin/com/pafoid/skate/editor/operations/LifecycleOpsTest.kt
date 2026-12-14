package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

/** Project lifecycle, project files and export operations on a headless session. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LifecycleOpsTest {
    // Not @TempDir: copied engine assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir = createTempDirectory("skate-lifecycle-ops").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = EmptyTemplate.ID, copyEngineDefaults = false)
        val project = ProjectCreator(Serializer()).create("First", dir, settings, PrefabsGenerator(Engine(), loadAssets = false)).getOrThrow()
        File(project.projectPath)
    }
    private val session by lazy { headlessEditorSession(projectFile.parentFile) }
    private val projectDir get() = session.project.getProjectDirectory()

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun call(op: Operation<*>, vararg args: Pair<String, Any>): OpResult =
        op.invoke(session, JsonObject(args.associate { (k, v) -> k to if (v is Boolean) JsonPrimitive(v) else JsonPrimitive(v.toString()) }))

    private fun ok(op: Operation<*>, vararg args: Pair<String, Any>): JsonObject {
        val result = call(op, *args)
        assertTrue(result is OpResult.Ok, "${op.id}: $result")
        return Json.parseToJsonElement((result as OpResult.Ok).data.toString()).let { it as? JsonObject ?: JsonObject(emptyMap()) }
    }

    private fun failed(op: Operation<*>, vararg args: Pair<String, Any>): String {
        val result = call(op, *args)
        assertTrue(result is OpResult.Failed, "${op.id}: $result")
        return (result as OpResult.Failed).message
    }

    @Test
    fun CreateOpenClose_SwitchTheSessionsProject() {
        val created = ok(ProjectLifecycleOps.create, "name" to "Second", "folder" to dir.path, "template" to EmptyTemplate.ID, "copyEngineDefaults" to false)
        assertEquals("Second", created["name"]!!.jsonPrimitive.content)
        assertEquals("Second", session.project.name)
        assertTrue(File(dir, "Second").isDirectory)

        assertEquals("First", ok(ProjectLifecycleOps.open, "path" to projectFile.parentFile.path)["name"]!!.jsonPrimitive.content)
        assertEquals(projectFile.absoluteFile, session.projectFile)

        ok(ProjectLifecycleOps.close)
        assertFalse(session.projects.hasProject())
        ok(ProjectLifecycleOps.open, "path" to projectFile.path)
        assertTrue(session.projects.hasProject())
    }

    @Test
    fun CreateAndOpen_ReportBadArguments() {
        assertTrue(failed(ProjectLifecycleOps.create, "name" to "X", "folder" to dir.path, "template" to "nope").contains("Unknown template"))
        assertTrue(failed(ProjectLifecycleOps.create, "name" to "X", "folder" to dir.path, "physicsBackend" to "havok").contains("must be one of"))
        assertTrue(failed(ProjectLifecycleOps.open, "path" to File(dir, "missing").path).contains("not found"))
    }

    @Test
    fun FileOps_CreateRenameMoveDelete_InsideTheProject() {
        ok(ProjectFileOps.create, "path" to "Assets/notes.txt", "content" to "hello")
        assertEquals("hello", File(projectDir, "Assets/notes.txt").readText())

        ok(ProjectFileOps.rename, "path" to "Assets/notes.txt", "newName" to "todo.txt")
        assertTrue(File(projectDir, "Assets/todo.txt").isFile)

        ok(ProjectFileOps.create, "path" to "Assets/Docs", "directory" to true)
        ok(ProjectFileOps.move, "path" to "Assets/todo.txt", "targetDir" to "Assets/Docs")
        val moved = File(projectDir, "Assets/Docs/todo.txt")
        assertTrue(moved.isFile)

        ok(ProjectFileOps.delete, "path" to "Assets/Docs/todo.txt")
        assertFalse(moved.exists())
        assertTrue(session.undo())
        assertTrue(moved.isFile, "undo restores the deleted file")
    }

    @Test
    fun FileOps_StayInsideTheProject_AndReportFailures() {
        assertTrue(failed(ProjectFileOps.create, "path" to "../outside.txt").contains("not inside the project"))
        assertFalse(File(dir, "outside.txt").exists())
        assertTrue(failed(ProjectFileOps.rename, "path" to "Assets", "newName" to "a/b").contains("plain file name"))
        File(projectDir, "Assets/taken.txt").writeText("x")
        assertTrue(call(ProjectFileOps.create, "path" to "Assets/taken.txt") is OpResult.Failed, "an existing file is not overwritten")
        assertEquals("x", File(projectDir, "Assets/taken.txt").readText())
    }

    @Test
    fun Export_PackOnly_WritesTheGamePack() {
        val out = File(dir, "Export")
        val result = ok(ExportOps.export, "target" to "PACK_ONLY", "outputDir" to out.path)
        assertTrue(File(out, "game.bin").isFile, "$result")
        assertTrue(failed(ExportOps.export, "target" to "PS9").contains("must be one of"))
    }
}
