package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.capture.CaptureImages
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.capture.CapturedFrame
import com.pafoid.skate.templates.EmptyTemplate
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import java.time.LocalDateTime
import kotlin.io.path.createTempDirectory

/** `scene.capture` on a headless session whose render host is a fake: options, request, result and attachments. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CaptureOpsTest {
    private val dir = createTempDirectory("skate-capture-op").toFile()

    /** Writes a 4 x 2 frame per shot; reports [errors] as logged. */
    private class FakeHost : RenderHost {
        val requests = ArrayList<CaptureRequest>()
        var errors = emptyList<String>()
        var opened = 0
        var closed = false

        override fun capture(request: CaptureRequest): CaptureOutcome {
            requests += request
            val frame = CapturedFrame(4, 2, ByteArray(4 * 2 * 4) { 0x7F })
            val shots = request.shots.map { f ->
                CaptureOutcome.Shot(f, File(request.outDir, "frame-%04d.png".format(f)).also { CaptureImages.writePng(frame, it) })
            }
            val sheet = if (request.sheet) File(request.outDir, "sheet.png").also { CaptureImages.writeSheet(shots.map { CaptureImages.Cell(frame, "f") }, it) } else null
            return CaptureOutcome(shots, sheet, ScenePlayer.Run(request.lastFrame, 1.0, emptyList()), errors, listOf("a warning"))
        }

        override fun close() {
            closed = true
        }
    }

    private val host = FakeHost()
    private val session = emptyHeadlessEditorSession({ host.opened++; host }) { _, _ -> }

    init {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "Shots")
            put("folder", dir.path)
            put("template", EmptyTemplate.ID)
            put("copyEngineDefaults", false)
        })
        check(created is OpResult.Ok) { "$created" }
        session.scenes.single().addChild(
            GameObject("Cam").addComponent(CameraComponent()).addComponent(Transform(Vector3f(0f, 1f, 5f))),
        )
    }

    @AfterAll
    fun cleanup() {
        session.close()
        assertTrue(host.closed, "the session closes its render host")
        runCatching { dir.deleteRecursively() }
    }

    private fun capture(args: JsonObject): OpResult = CaptureOps.capture.invoke(session, args)

    private fun ok(args: JsonObject): OpResult.Ok = capture(args).let { assertTrue(it is OpResult.Ok, "$it"); it as OpResult.Ok }

    @Test
    fun Capture_IsAFileOperationThatNeedsADisplay() {
        assertTrue(CaptureOps.capture.needsDisplay)
        assertEquals(OpKind.FILE, CaptureOps.capture.kind)
        assertTrue(EditorOperations.find("scene.capture") === CaptureOps.capture)
        assertFalse(QueryOps.sceneRun.needsDisplay, "data operations stay headless")
        assertEquals("file, needs display", OperationDocs.kind(CaptureOps.capture))
    }

    @Test
    fun Capture_OneShot_SendsTheScenesStateToTheHost_AndAttachesThePng() {
        val scene = session.scenes.single()
        val result = ok(buildJsonObject { put("frames", 5); put("width", 320); put("height", 200) })
        val request = host.requests.last()
        assertEquals(listOf(5), request.shots)
        assertEquals(320 to 200, request.width to request.height)
        assertEquals(CaptureViewSpec.Game, request.view)
        assertTrue(request.ui)
        assertFalse(request.sheet, "one shot: no sheet")
        assertEquals(session.projectFile, request.projectFile)
        assertTrue(request.snapshot.decode(session.engine.serializer).findFirstByName("Cam") != null, "unsaved edits reach the host")
        assertEquals(scene.name, request.sceneName)
        assertTrue(request.outDir.path.replace('\\', '/').contains("/Captures/capture/${scene.name}-"), request.outDir.path)

        val data = result.data.jsonObject
        val shot = data["shots"]!!.jsonArray.single().jsonObject
        assertEquals(5, shot["frame"]!!.jsonPrimitive.int)
        assertTrue(shot["path"]!!.jsonPrimitive.content.startsWith("Captures/capture/"), "project-relative: $shot")
        assertEquals(JsonNull, data["sheet"])
        assertEquals(5, data["stats"]!!.jsonObject["frames"]!!.jsonPrimitive.int)
        assertEquals(listOf("a warning"), data["warnings"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(1, result.attachments.size)
        assertEquals(OpAttachment.PNG, result.attachments.single().mimeType)
        assertTrue(result.attachments.single().file.isFile)
        assertFalse(result.hasErrors)
        assertEquals(1, host.opened, "one host for the session")
    }

    @Test
    fun Capture_SeveralShots_WritesASheet_AndAttachesOnlyIt() {
        val out = File(dir, "out")
        val result = ok(buildJsonObject { put("at", "60, 0,60,120"); put("out", out.path) })
        val request = host.requests.last()
        assertEquals(listOf(0, 60, 120), request.shots)
        assertTrue(request.sheet)
        assertEquals(out.absoluteFile, request.outDir.absoluteFile)
        assertEquals(3, result.data.jsonObject["shots"]!!.jsonArray.size)
        assertEquals(listOf("sheet.png"), result.attachments.map { it.file.name })
    }

    @Test
    fun Capture_ChoosesTheView() {
        ok(buildJsonObject { put("camera", "Cam"); put("ui", false) })
        assertEquals(CaptureViewSpec.Camera("Cam"), host.requests.last().view)
        assertFalse(host.requests.last().ui)
        ok(buildJsonObject { put("view", "1, 2,3"); put("yaw", 90); put("pitch", 10); put("fov", 45) })
        assertEquals(CaptureViewSpec.Free(Vector3f(1f, 2f, 3f), 90f, 10f, 45f), host.requests.last().view)
        ok(buildJsonObject { put("view", "0,5,5"); put("lookAt", "Cam") })
        assertEquals(CaptureViewSpec.LookAt(Vector3f(0f, 5f, 5f), "Cam", 60f), host.requests.last().view)
    }

    @Test
    fun Capture_LoggedErrors_MarkTheResult() {
        host.errors = listOf("Script error")
        try {
            val result = ok(JsonObject(emptyMap()))
            assertTrue(result.hasErrors)
            assertEquals(listOf("Script error"), result.data.jsonObject["errors"]!!.jsonArray.map { it.jsonPrimitive.content })
        } finally {
            host.errors = emptyList()
        }
    }

    @Test
    fun Capture_RefusesBadOptions_BeforeOpeningAWindow() {
        val before = host.requests.size
        fun failure(args: JsonObject) = (capture(args) as? OpResult.Failed)?.message ?: error("$args should fail")
        assertTrue("both" in failure(buildJsonObject { put("camera", "Cam"); put("view", "0,0,0") }))
        assertTrue("needs 'view'" in failure(buildJsonObject { put("lookAt", "Cam") }))
        assertTrue("needs 'view'" in failure(buildJsonObject { put("yaw", 3) }))
        assertTrue("not both" in failure(buildJsonObject { put("view", "0,0,0"); put("lookAt", "Cam"); put("yaw", 1) }))
        assertTrue("x,y,z" in failure(buildJsonObject { put("view", "1,2") }))
        assertTrue("width" in failure(buildJsonObject { put("width", 8) }))
        assertTrue("'at'" in failure(buildJsonObject { put("at", "1,-2") }))
        assertTrue("frames" in failure(buildJsonObject { put("frames", -1) }))
        assertTrue("not found" in failure(buildJsonObject { put("camera", "Nobody") }))
        assertTrue("Input timeline" in failure(buildJsonObject { put("input", "[{\"frame\": 0}]") }))
        assertEquals(before, host.requests.size)
    }

    @Test
    fun DefaultOutDir_IsStampedPerSceneAndNeverReused() {
        val now = LocalDateTime.of(2026, 12, 15, 10, 30, 5)
        val first = CaptureOps.defaultOutDir(dir, "capture", "Main Scene", now)
        assertEquals(File(dir, "Captures/capture/Main_Scene-20261215-103005"), first)
        first.mkdirs()
        assertEquals(File(dir, "Captures/capture/Main_Scene-20261215-103005-2"), CaptureOps.defaultOutDir(dir, "capture", "Main Scene", now))
    }

    @Test
    fun ASessionWithNoRenderHost_RefusesPixelOperations() {
        val bare = EditorSession(session.engine, session.projects, session.undoRedo)
        val e = assertThrows(OpFailure::class.java) { bare.renderHost() }
        assertTrue(e.message!!.contains("CLI"), e.message)
    }
}
