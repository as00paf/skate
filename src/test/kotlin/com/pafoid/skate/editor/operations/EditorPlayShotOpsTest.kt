package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.capture.CaptureImages
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.capture.CapturedFrame
import com.pafoid.skate.templates.EmptyTemplate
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
        EditorOperations.find(id)!!.invoke(session, Json.parseToJsonElement(args).jsonObject)

    @Test
    fun Script_SelectSetPlayShot_RunsAndRestoresTheEditState() {
        val script = File("docs/testing/CLI-49.jsonl").readLines().filter { it.isNotBlank() && !it.startsWith("#") }
        val scene = session.scenes.single()
        var played: OpResult.Ok? = null
        var shot: OpResult.Ok? = null
        var undoAfterEdits = -1
        script.forEach { line ->
            val call = Json.parseToJsonElement(line).jsonObject
            val id = call["op"]!!.jsonPrimitive.content
            if (id == "editor.play") undoAfterEdits = session.undoRedo.getUndoCount()
            val result = EditorOperations.find(id)!!.invoke(session, call["args"]!!.jsonObject)
            assertTrue(result is OpResult.Ok, "$line: $result")
            if (id == "editor.play") played = result as OpResult.Ok
            if (id == "editor.shot") shot = result as OpResult.Ok
        }
        val crate = session.entity(scene, "Crate")
        assertEquals(2f, crate.getComponent<Transform>()!!.translation.y, "the inspector edit survives Play")
        assertEquals(listOf(crate), scene.selectedGameObjects.toList())
        assertEquals(undoAfterEdits, session.undoRedo.getUndoCount())
        val data = played!!.data.jsonObject
        assertTrue(data["restored"]!!.jsonPrimitive.boolean)
        assertEquals(30, data["frames"]!!.jsonPrimitive.int)
        val path = shot!!.data.jsonObject["shots"]!!.jsonArray.single().jsonObject["path"]!!.jsonPrimitive.content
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
            assertEquals("editor", played.data.jsonObject["player"]!!.jsonPrimitive.content)
            assertTrue(played.data.jsonObject["restored"]!!.jsonPrimitive.boolean)
            assertTrue(call("editor.action", """{"id":"create.3d.cube"}""") is OpResult.Ok)
            assertEquals(listOf("create.3d.cube"), host.ran)
            assertTrue(call("editor.action", """{"id":"nope"}""") is OpResult.Failed)
            val listed = (call("editor.actions", "{}") as OpResult.Ok).data.jsonArray.map { it.jsonObject }
            assertEquals(listOf("create.3d.cube", "edit.undo"), listed.map { it["id"]!!.jsonPrimitive.content })
            assertEquals("entity.create_primitive", listed[0]["operation"]!!.jsonPrimitive.content)
            assertEquals("Ctrl+Z", listed[1]["shortcut"]!!.jsonPrimitive.content)
            assertTrue(!listed[1]["enabled"]!!.jsonPrimitive.boolean)
        } finally {
            session.uiHost = null
        }
    }

    @Test
    fun EditorActionAndActions_Headless_FailNamingTheEditorWindow() {
        listOf(call("editor.action", """{"id":"create.3d.cube"}"""), call("editor.actions", "{}")).forEach {
            val failed = it as OpResult.Failed
            assertTrue(failed.message.contains("editor window"), failed.message)
        }
    }
}
