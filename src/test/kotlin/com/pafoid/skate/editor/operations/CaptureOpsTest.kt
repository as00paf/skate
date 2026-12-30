package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.capture.CaptureImages
import com.pafoid.skate.editor.settings.ViewportAspect
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.project.AspectMode
import com.pafoid.skate.engine.project.DisplaySettings
import com.pafoid.skate.engine.render.capture.CapturedFrame
import com.pafoid.skate.engine.ui.UiInsets
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.testing.orFail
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

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CaptureOpsTest {
    private val dir = createTempDirectory("skate-capture-op").toFile()

    private class FakeHost : RenderHost {
        val requests = ArrayList<CaptureRequest>()
        var errors = emptyList<String>()
        var opened = 0
        var closed = false

        override fun capture(request: CaptureRequest): CaptureOutcome {
            requests += request
            val frame = CapturedFrame(4, 2, ByteArray(4 * 2 * 4) { 0x7F })
            val shots = request.shots.mapIndexed { i, f ->
                CaptureOutcome.Shot(f, request.shotFile(i, f).also { CaptureImages.writePng(frame, it) })
            }
            val onSheet = shots.filter { request.onSheet(it.frame) }
            val sheet = if (request.sheet) File(request.outDir, "sheet.png").also { CaptureImages.writeSheet(onSheet.map { CaptureImages.Cell(frame, "f") }, it) } else null
            return CaptureOutcome(shots, sheet, ScenePlayer.Run(request.lastFrame, 1.0, emptyList()), errors, listOf("a warning"))
        }

        override fun close() {
            closed = true
        }
    }

    private class FakeEncoder : VideoEncoder {
        var missing = false
        var failure: String? = null
        val calls = ArrayList<List<Any>>()

        override fun unavailable(): String? = if (missing) FfmpegEncoder.NO_FFMPEG else null

        override fun encode(framesDir: File, pattern: String, fps: Int, video: File) {
            calls += listOf(framesDir, pattern, fps, video)
            failure?.let { throw OpFailure(it) }
            assertTrue(File(framesDir, pattern.format(0)).isFile, "the sequence starts at 0")
            video.writeBytes(byteArrayOf(1))
        }
    }

    private val host = FakeHost()
    private val encoder = FakeEncoder()
    private val session = emptyHeadlessEditorSession({ host.opened++; host }) { _, _ -> }.also { it.videoEncoder = encoder }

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
    fun Capture_Language_DefaultsToTheGameLanguage_TakesAnyProjectLanguage_AndRejectsOthers() {
        val project = session.project
        val languages = project.supportedLanguages
        try {
            project.supportedLanguages = listOf("en", "fr")
            fun shownLanguage() =
                ok(buildJsonObject { put("frames", 0) }).data.jsonObject.getValue("language").jsonPrimitive.content
            assertEquals("en", shownLanguage())
            assertEquals("en", host.requests.last().language, "a new project's game language")

            val french = ProjectSettingsOps.setGameLanguage.invoke(session, buildJsonObject { put("locale", "fr") })
            assertTrue(french is OpResult.Ok, "$french")
            assertEquals("fr", shownLanguage())
            assertEquals("fr", host.requests.last().language, "project.setGameLanguage is what editor Play shows")

            ok(buildJsonObject { put("frames", 0); put("language", "en") })
            assertEquals("en", host.requests.last().language)
            val recorded = CaptureOps.record.invoke(
                session,
                buildJsonObject { put("frames", 2); put("format", "frames"); put("language", "en") },
            )
            assertTrue(recorded is OpResult.Ok, "$recorded")
            assertEquals("en", host.requests.last().language, "scene.record takes it too")

            val requests = host.requests.size
            val wrong = capture(buildJsonObject { put("language", "de") })
            assertTrue(wrong is OpResult.Failed && "en, fr" in wrong.message, "$wrong")
            assertEquals(requests, host.requests.size, "no render for a language the project does not have")
        } finally {
            ProjectSettingsOps.setGameLanguage.invoke(session, buildJsonObject { put("locale", "en") })
            project.supportedLanguages = languages
        }
    }

    private fun preview(args: JsonObject) = ViewportOps.setAspectPreview.invoke(session, args)

    private fun lastImage() = host.requests.last().let { Triple(it.width, it.height, it.safeArea) }

    @Test
    fun Capture_AspectPreview_RendersTheLargestRectOfTheRatio_WithTheSimulatedNotch() {
        try {
            preview(buildJsonObject { put("aspect", "9:19.5"); put("safeArea", true) })
            ok(buildJsonObject { put("frames", 0) })
            assertEquals(Triple(332, 720, UiInsets(top = 44)), lastImage())

            preview(buildJsonObject { put("aspect", "32:9") })
            val recorded = CaptureOps.record.invoke(
                session, buildJsonObject { put("frames", 1); put("format", "frames") },
            )
            assertTrue(recorded is OpResult.Ok, "$recorded")
            assertEquals(Triple(1280, 360, UiInsets.NONE), lastImage())

            preview(buildJsonObject { put("aspect", "project") })
            session.project.display = DisplaySettings(AspectMode.FIXED, fixedAspect = 4f / 3f)
            ok(buildJsonObject { put("frames", 0); put("width", 800); put("height", 400) })
            assertEquals(Triple(533, 400, UiInsets.NONE), lastImage(), "a FIXED project aspect is the default")
        } finally {
            session.project.display = DisplaySettings()
            session.viewport.viewportAspect = ViewportAspect()
        }
        ok(buildJsonObject { put("frames", 0); put("width", 800); put("height", 400) })
        host.requests.last().let { assertEquals(800 to 400, it.width to it.height, "free: the requested size") }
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
        assertEquals(session.projectFile, request.project.getProjectFile())
        assertTrue(request.snapshot.decode(session.engine.serializer).findFirstByName("Cam") != null, "unsaved edits reach the host")
        assertEquals(scene.name, request.sceneName)
        assertTrue(request.outDir.path.replace('\\', '/').contains("/Captures/capture/${scene.name}-"), request.outDir.path)

        val data = result.data.jsonObject
        val shot = data.getValue("shots").jsonArray.single().jsonObject
        assertEquals(5, shot.getValue("frame").jsonPrimitive.int)
        assertTrue(
            shot.getValue("path").jsonPrimitive.content.startsWith("Captures/capture/"),
            "project-relative: $shot",
        )
        assertEquals(JsonNull, data["sheet"])
        assertEquals(5, data.getValue("stats").jsonObject.getValue("frames").jsonPrimitive.int)
        assertEquals(listOf("a warning"), data.getValue("warnings").jsonArray.map { it.jsonPrimitive.content })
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
        assertEquals(3, result.data.jsonObject.getValue("shots").jsonArray.size)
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
            assertEquals(
                listOf("Script error"),
                result.data.jsonObject.getValue("errors").jsonArray.map { it.jsonPrimitive.content },
            )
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
    fun CaptureAndRecord_RefuseCodeThatDoesNotCompile_BeforeRendering() {
        val code = File(session.projectFile.parentFile, "Code/Broken.kt")
        code.apply { parentFile.mkdirs() }.writeText("package broken\n\nval speed: Int = \"fast\"\n")
        val rendered = host.requests.size
        try {
            CodeOps.build.invoke(session, buildJsonObject { })
            listOf(CaptureOps.capture, CaptureOps.record).forEach { operation ->
                val refused = operation.invoke(session, buildJsonObject { put("frames", 2) })
                assertTrue(refused is OpResult.Failed && "Code/Broken.kt:3" in refused.message, "$refused")
            }
            assertEquals(rendered, host.requests.size)
        } finally {
            code.parentFile.deleteRecursively()
            CodeOps.build.invoke(session, buildJsonObject { })
        }
    }

    private fun record(args: JsonObject): OpResult.Ok =
        CaptureOps.record.invoke(session, args).let { assertTrue(it is OpResult.Ok, "$it"); it as OpResult.Ok }

    private fun projectFile(data: JsonObject, key: String) =
        File(session.projectFile.parentFile, data[key].orFail().jsonPrimitive.content)

    @Test
    fun Record_IsAFileOperationThatNeedsADisplay() {
        assertTrue(CaptureOps.record.needsDisplay)
        assertEquals(OpKind.FILE, CaptureOps.record.kind)
        assertTrue(EditorOperations.find("scene.record") === CaptureOps.record)
    }

    @Test
    fun Record_Defaults_TenSecondsAt30Fps_EncodesTheMp4_AndDropsTheFrames() {
        val before = encoder.calls.size
        val result = record(JsonObject(emptyMap()))
        val request = host.requests.last()
        assertEquals((0..600 step 2).toList(), request.shots, "10 s at dt 1/60, every 2nd frame rendered")
        assertTrue(request.sequence)
        assertEquals(File(request.outDir, "frames"), request.framesDir)
        assertEquals(12, request.sheetShots.orFail().size)
        assertEquals(
            listOf(0, 600),
            listOf(request.sheetShots.orFail().first(), request.sheetShots.orFail().last()),
            "spread over the whole clip",
        )
        assertEquals(1280 to 720, request.width to request.height)
        assertTrue(request.outDir.path.replace('\\', '/').contains("/Captures/record/"), request.outDir.path)

        val call = encoder.calls.drop(before).single()
        assertEquals(listOf(request.framesDir, CaptureRequest.SEQUENCE_PATTERN, 30), call.take(3))
        val data = result.data.jsonObject
        assertTrue(projectFile(data, "video").isFile)
        assertTrue(data.getValue("video").jsonPrimitive.content.endsWith("video.mp4"))
        assertEquals(JsonNull, data["frames"], "the sequence is dropped once the mp4 is there")
        assertFalse(request.framesDir.exists())
        assertFalse("videoNote" in data)
        assertTrue(projectFile(data, "sheet").isFile)
        assertEquals(listOf("sheet.png"), result.attachments.map { it.file.name }, "the MCP tool returns the sheet")
        assertEquals(600, data.getValue("stats").jsonObject.getValue("frames").jsonPrimitive.int)
        assertFalse(result.hasErrors)
    }

    @Test
    fun Record_WithoutFfmpeg_KeepsTheFramesAndTheSheet_AndSaysTheMp4NeedsFfmpeg() {
        encoder.missing = true
        try {
            val before = encoder.calls.size
            val result = record(buildJsonObject { put("seconds", 1); put("fps", 10) })
            assertEquals(before, encoder.calls.size, "no encoder to call")
            val request = host.requests.last()
            assertEquals((0..60 step 6).toList(), request.shots)
            val data = result.data.jsonObject
            assertEquals(JsonNull, data["video"])
            val note = data.getValue("videoNote").jsonPrimitive.content
            assertTrue("mp4 needs ffmpeg" in note && "frames were kept" in note, note)
            val frames = data.getValue("frames").jsonObject
            assertEquals(11, frames.getValue("count").jsonPrimitive.int)
            val folder = File(session.projectFile.parentFile, frames.getValue("folder").jsonPrimitive.content)
            assertEquals((0..10).map { "frame-%05d.png".format(it) }, folder.list().orFail().sorted())
            assertTrue(projectFile(data, "sheet").isFile)
            assertEquals(1, result.attachments.size)
            assertFalse(result.hasErrors, "a missing ffmpeg is not a failure")
        } finally {
            encoder.missing = false
        }
    }

    @Test
    fun Record_FfmpegFailure_KeepsTheFrames_AndReportsWhy() {
        encoder.failure = "ffmpeg failed (exit 1): Unknown encoder 'libx264'"
        try {
            val data = record(buildJsonObject { put("frames", 4); put("fps", 60) }).data.jsonObject
            assertEquals(listOf(0, 1, 2, 3, 4), host.requests.last().shots)
            assertEquals(JsonNull, data["video"])
            assertTrue("libx264" in data.getValue("videoNote").jsonPrimitive.content)
            assertEquals(5, data.getValue("frames").jsonObject.getValue("count").jsonPrimitive.int)
        } finally {
            encoder.failure = null
        }
    }

    @Test
    fun Record_FramesFormat_KeepFrames_AndNoSheet() {
        val before = encoder.calls.size
        val frames = record(buildJsonObject { put("frames", 10); put("format", "frames"); put("sheet", 0) })
        assertEquals(before, encoder.calls.size, "format frames encodes nothing")
        assertFalse(host.requests.last().sheet)
        assertEquals(JsonNull, frames.data.jsonObject["video"])
        assertFalse("videoNote" in frames.data.jsonObject)
        assertEquals(JsonNull, frames.data.jsonObject["sheet"])
        assertTrue(frames.attachments.isEmpty())

        val kept = record(buildJsonObject { put("frames", 10); put("keepFrames", true); put("camera", "Cam") })
        assertEquals(CaptureViewSpec.Camera("Cam"), host.requests.last().view)
        val data = kept.data.jsonObject
        assertTrue(projectFile(data, "video").isFile)
        assertEquals(
            6,
            data.getValue("frames").jsonObject.getValue("count").jsonPrimitive.int,
            "frames 0..10 at 30 fps: every 2nd",
        )
        assertTrue(host.requests.last().framesDir.isDirectory, "keepFrames keeps the sequence next to the mp4")
    }

    @Test
    fun Record_RefusesBadOptions_BeforeOpeningAWindow() {
        val before = host.requests.size
        fun failure(args: JsonObject) = (CaptureOps.record.invoke(session, args) as? OpResult.Failed)?.message ?: error("$args should fail")
        assertTrue("not both" in failure(buildJsonObject { put("seconds", 2); put("frames", 10) }))
        assertTrue("simulation rate" in failure(buildJsonObject { put("fps", 120) }))
        assertTrue("format" in failure(buildJsonObject { put("format", "gif") }))
        assertTrue("'sheet'" in failure(buildJsonObject { put("sheet", 99) }))
        assertTrue("'frames'" in failure(buildJsonObject { put("frames", 0) }))
        assertTrue("'seconds'" in failure(buildJsonObject { put("seconds", -1) }))
        assertTrue("At most" in failure(buildJsonObject { put("seconds", 3600) }))
        assertTrue("needs 'view'" in failure(buildJsonObject { put("lookAt", "Cam") }))
        assertTrue("not found" in failure(buildJsonObject { put("camera", "Nobody") }))
        assertEquals(before, host.requests.size)
    }

    @Test
    fun VideoFrames_RenderTheSimulatedFrameClosestToEachVideoFrame() {
        assertEquals(listOf(0, 2, 4, 6), CaptureOps.videoFrames(6, 1f / 60, 30))
        assertEquals((0..6).toList(), CaptureOps.videoFrames(6, 1f / 60, 60), "fps equal to the simulation rate: every frame")
        assertEquals(listOf(0, 2, 3, 5, 7, 8, 10), CaptureOps.videoFrames(10, 1f / 50, 30), "a step that is not whole rounds")
        assertEquals(listOf(0), CaptureOps.videoFrames(1, 1f / 60, 1))
    }

    @Test
    fun SheetFrames_SpreadOverTheClip() {
        val shots = (0..100 step 10).toList()
        assertEquals(listOf(0, 50, 100), CaptureOps.sheetFrames(shots, 3))
        assertEquals(shots, CaptureOps.sheetFrames(shots, 40), "fewer shots than cells: all of them")
        assertEquals(listOf(50), CaptureOps.sheetFrames(shots, 1))
        assertEquals(emptyList<Int>(), CaptureOps.sheetFrames(shots, 0))
        assertEquals(12, CaptureOps.sheetFrames((0..300).toList(), 12).distinct().size)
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
        assertTrue(e.message.orFail().contains("CLI"), e.message)
    }
}
