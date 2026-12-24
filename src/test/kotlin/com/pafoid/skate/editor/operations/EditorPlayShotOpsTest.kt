package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.capture.CaptureImages
import com.pafoid.skate.editor.ui.actions.EditorActions
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.capture.CapturedFrame
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

/** editor.play and editor.shot, and the CLI-49 acceptance script, on a headless session with a fake render host. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class EditorPlayShotOpsTest {
    private val dir = createTempDirectory("skate-editor-play-shot").toFile()

    private class PngHost : RenderHost {
        override fun capture(request: CaptureRequest): CaptureOutcome {
            val frame = CapturedFrame(4, 2, ByteArray(4 * 2 * 4) { 0x7F })
            val shots = request.shots.mapIndexed { i, f ->
                CaptureOutcome.Shot(f, request.shotFile(i, f).also { CaptureImages.writePng(frame, it) })
            }
            val run = ScenePlayer.Run(request.lastFrame, 1.0, emptyList())
            return CaptureOutcome(shots, null, run, emptyList(), emptyList())
        }

        override fun close() = Unit
    }

    private val session = emptyHeadlessEditorSession({ PngHost() }) { _, _ -> }

    init {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "PlayShot")
            put("folder", dir.path)
            put("template", EmptyTemplate.ID)
            put("copyEngineDefaults", false)
        })
        check(created is OpResult.Ok) { "$created" }
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun call(id: String, args: String): OpResult =
        requireNotNull(EditorOperations.find(id)).invoke(session, Json.parseToJsonElement(args).jsonObject)

    @Test
    fun Script_SelectSetPlayShot_RunsAndRestoresTheEditState() {
        val script = File("docs/testing/CLI-49.jsonl").readLines().filter { it.isNotBlank() && !it.startsWith("#") }
        val scene = session.scenes.single()
        var played: OpResult.Ok? = null
        var shot: OpResult.Ok? = null
        var undoAfterEdits = -1
        script.forEach { line ->
            val call = Json.parseToJsonElement(line).jsonObject
            val id = call.getValue("op").jsonPrimitive.content
            if (id == "editor.play") undoAfterEdits = session.undoRedo.getUndoCount()
            val result = requireNotNull(EditorOperations.find(id)).invoke(session, call.getValue("args").jsonObject)
            assertTrue(result is OpResult.Ok, "$line: $result")
            if (id == "editor.play") played = result as OpResult.Ok
            if (id == "editor.shot") shot = result as OpResult.Ok
        }
        val crate = session.entity(scene, "Crate")
        assertEquals(2f, crate.requireComponent<Transform>().translation.y, "the inspector edit survives Play")
        assertEquals(listOf(crate), scene.selectedGameObjects.toList())
        assertEquals(undoAfterEdits, session.undoRedo.getUndoCount())
        val data = played.orFail().data.jsonObject
        assertTrue(data.getValue("restored").jsonPrimitive.boolean)
        assertEquals(30, data.getValue("frames").jsonPrimitive.int)
        val shots = requireNotNull(shot).data.jsonObject.getValue("shots").jsonArray
        val path = shots.single().jsonObject.getValue("path").jsonPrimitive.content
        val png = File(session.projectFile.parentFile, path)
        assertTrue(png.isFile && png.length() > 0, "the shot is written: $png")
    }

    @Test
    fun EditorPlay_IsHeadless_AndEditorShotNeedsADisplay() {
        assertTrue(!EditorAutomationOps.play.needsDisplay)
        assertTrue(EditorAutomationOps.shot.needsDisplay)
        assertTrue(call("editor.play", """{"scene":"Nope"}""") is OpResult.Failed)
    }

    private class FakeHost : EditorUiHost {
        val played = mutableListOf<Int>()
        val ran = mutableListOf<String>()

        override fun play(frames: Int, dt: Float) {
            played += frames
        }

        override fun action(id: String, args: JsonObject) {
            if (id != "create.3d.cube") throw OpFailure("No action '$id'")
            ran += id
        }

        override fun actions() = listOf(
            UiAction(
                "create.3d.cube", "Cube", enabled = true, shortcut = null, params = emptyMap(),
                operation = "entity.create_primitive",
            ),
            UiAction("edit.undo", "Undo", enabled = false, shortcut = "Ctrl+Z", params = emptyMap(), operation = null),
        )
    }

    @Test
    fun EditorPlayAndAction_InTheEditorWindow_UseTheHost() {
        val host = FakeHost()
        session.uiHost = host
        try {
            val played = call("editor.play", """{"frames":12}""") as OpResult.Ok
            assertEquals(listOf(12), host.played)
            assertEquals("editor", played.data.jsonObject.getValue("player").jsonPrimitive.content)
            assertTrue(played.data.jsonObject.getValue("restored").jsonPrimitive.boolean)
            assertTrue(call("editor.action", """{"id":"create.3d.cube"}""") is OpResult.Ok)
            assertEquals(listOf("create.3d.cube"), host.ran)
            assertTrue(call("editor.action", """{"id":"nope"}""") is OpResult.Failed)
            val listed = (call("editor.actions", "{}") as OpResult.Ok).data.jsonArray.map { it.jsonObject }
            assertEquals(listOf("create.3d.cube", "edit.undo"), listed.map { it.getValue("id").jsonPrimitive.content })
            assertEquals("entity.create_primitive", listed[0].getValue("operation").jsonPrimitive.content)
            assertEquals("Ctrl+Z", listed[1].getValue("shortcut").jsonPrimitive.content)
            assertTrue(!listed[1].getValue("enabled").jsonPrimitive.boolean)
        } finally {
            session.uiHost = null
        }
    }

    @Test
    fun EditorAction_Headless_FailsNamingTheEditorWindow() {
        val failed = call("editor.action", """{"id":"create.3d.cube"}""") as OpResult.Failed
        assertTrue(failed.message.contains("editor window"), failed.message)
    }

    @Test
    fun EditorActions_Headless_ListsTheRegistry_InEnglish_WithoutEnabled() {
        val listed = (call("editor.actions", "{}") as OpResult.Ok).data.jsonArray.map { it.jsonObject }
        assertEquals(EditorActions.all.map { it.id }, listed.map { it.getValue("id").jsonPrimitive.content })
        assertTrue(listed.none { "enabled" in it }, "no window: nothing says whether an action can run now")
        val cube = listed.single { it.getValue("id").jsonPrimitive.content == "create.3d.cube" }
        assertEquals("context.viewport.create_3d_object.cube", cube.getValue("labelKey").jsonPrimitive.content)
        assertEquals("Cube", cube.getValue("label").jsonPrimitive.content)
        assertEquals("entity.createPrimitive", cube.getValue("operation").jsonPrimitive.content)
        assertTrue(cube.getValue("keywords").jsonArray.any { it.jsonPrimitive.content == "primitive" })
        assertTrue(cube.getValue("icon").jsonPrimitive.content.isNotEmpty())
        val undo = listed.single { it.getValue("id").jsonPrimitive.content == "edit.undo" }
        assertEquals("Ctrl+Z", undo.getValue("shortcut").jsonPrimitive.content)
        val show = listed.single { it.getValue("id").jsonPrimitive.content == EditorActions.WINDOW_SHOW }
        assertTrue("name" in show.getValue("params").jsonObject)
    }
}
