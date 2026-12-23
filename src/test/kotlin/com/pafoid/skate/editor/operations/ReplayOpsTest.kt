package com.pafoid.skate.editor.operations

import com.pafoid.skate.templates.EmptyTemplate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ReplayOpsTest {
    private class FakeHost : RenderHost {
        val requests = ArrayList<ReplayVideoRequest>()
        var errors = emptyList<String>()

        override fun capture(request: CaptureRequest): CaptureOutcome = error("not a capture")

        override fun exportReplay(request: ReplayVideoRequest, progress: ReplayProgress): ReplayVideoOutcome {
            requests += request
            request.video.file.writeBytes(byteArrayOf(1, 2, 3))
            (1..request.frames).forEach { progress.report(ReplayPhase.PLAY, it, request.frames) }
            val run = ScenePlayer.Run(request.frames, 1.0, listOf("Fly"))
            val frames = Math.round(request.range.seconds * request.video.fps).toInt()
            return ReplayVideoOutcome(run, request.video.file, request.range, frames, errors, listOf("a warning"))
        }

        override fun close() = Unit
    }

    private val dir = createTempDirectory("skate-replay-op").toFile()
    private val host = FakeHost()
    private val console = ArrayList<String>()
    private val session = emptyHeadlessEditorSession({ host }) { text, _ -> console += text }

    init {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "Replays")
            put("folder", dir.path)
            put("template", EmptyTemplate.ID)
            put("copyEngineDefaults", false)
        })
        check(created is OpResult.Ok) { "$created" }
    }

    private val projectDir: File get() = session.projectFile.parentFile

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun invoke(args: JsonObjectBuilder.() -> Unit): OpResult =
        ReplayOps.export.invoke(session, buildJsonObject(args))

    private fun export(args: JsonObjectBuilder.() -> Unit): JsonObject {
        val result = invoke(args)
        check(result is OpResult.Ok) { "$result" }
        return result.data.jsonObject
    }

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    private fun refused(message: String, args: JsonObjectBuilder.() -> Unit) {
        val before = host.requests.size
        val result = invoke(args)
        assertTrue(result is OpResult.Failed && message in result.message, "$message: $result")
        assertEquals(before, host.requests.size, "nothing is rendered")
    }

    @Test
    fun ReplayExport_IsAFileOperationThatNeedsADisplay() {
        assertTrue(EditorOperations.find("replay.export") === ReplayOps.export)
        assertTrue(ReplayOps.export.needsDisplay)
        assertEquals(OpKind.FILE, ReplayOps.export.kind)
    }

    @Test
    fun Defaults_ExportTheWholePlayWithSoundAndNoHud_AtTheSharePreset() {
        val data = export { put("seconds", 2); put("out", "Videos/take") }
        val request = host.requests.last()
        val extension = request.encoder.fileExtension
        assertEquals(File(projectDir, "Videos/take.$extension").absoluteFile.normalize(), request.video.file)
        assertEquals("Videos/take.$extension", data.text("video"))
        assertEquals("3", data.text("bytes"))
        assertEquals(Triple(1920, 1080, 30), request.video.let { Triple(it.width, it.height, it.fps) })
        assertEquals(ReplayVideoCamera.RECORDED, request.camera)
        assertFalse(request.ui)
        assertTrue(request.sound)
        assertEquals("en", request.language)
        assertEquals(60, request.range.seconds.times(30).toInt(), "2 s give 60 video frames")
        assertEquals("60", data.text("frames"))
        assertTrue(console.any { "Replay export, play: 50 %" in it }, "$console")
        assertEquals("[\"a warning\"]", data.getValue("warnings").toString())
    }

    @Test
    fun MarksSizeAndCamera_ReachTheHost_AndThePlayStopsAfterTheOutMark() {
        val timeline = """[{"frame":0,"action":"Fly","press":true}]"""
        val data = export {
            put("seconds", 10); put("from", 1); put("to", 3); put("preset", "SMOOTH"); put("width", 640)
            put("height", 360); put("fps", 24); put("camera", "game"); put("ui", true); put("sound", false)
            put("input", timeline); put("out", "marks.avi")
        }
        val request = host.requests.last()
        assertEquals("avi", request.encoder.fileExtension)
        assertEquals(1.0, request.range.start, 1e-9)
        assertEquals(3.0, request.range.end, 1e-9)
        assertTrue(request.frames in 183..184, "${request.frames}")
        assertEquals(Triple(640, 360, 24), request.video.let { Triple(it.width, it.height, it.fps) })
        assertEquals(20_000_000, request.video.videoBitsPerSecond)
        assertEquals(ReplayVideoCamera.GAME, request.camera)
        assertTrue(request.ui)
        assertFalse(request.sound)
        assertEquals("[\"Fly\"]", data.getValue("unknownActions").toString())
    }

    @Test
    fun AScenario_DrivesThePlay() {
        File(projectDir, "Scenarios/jump.scenario.json").apply {
            parentFile.mkdirs()
            writeText("""{"frames": 90, "dt": 0.02, "input": [{"frame": 1, "action": "Jump", "tap": true}]}""")
        }
        export { put("scenario", "Scenarios/jump.scenario.json"); put("out", "jump.avi") }
        val request = host.requests.last()
        assertEquals(0.02f, request.dt)
        assertEquals(1.8, request.range.seconds, 1e-6)
        assertTrue(request.timeline != null)

        refused("not both") { put("scenario", "a.json"); put("scene", "MainScene"); put("out", "x.avi") }
        refused("Scenario missing.json") { put("scenario", "missing.json"); put("out", "x.avi") }
    }

    @Test
    fun LoggedErrors_FailTheCall_AndTheVideoIsStillReported() {
        host.errors = listOf("Script error")
        try {
            val result = invoke { put("seconds", 1); put("out", "broken.avi") }
            assertTrue(result is OpResult.Ok && result.hasErrors, "$result")
        } finally {
            host.errors = emptyList()
        }
    }

    @Test
    fun BadArguments_AreRefusedBeforeAnythingRenders() {
        refused("requires 'out'") { put("seconds", 1) }
        refused(".avi videos: 'out' is .mkv") { put("out", "x.mkv") }
        refused("'out' is a folder") { put("out", ".") }
        refused("'width' must be even") { put("width", 641); put("out", "x.avi") }
        refused("'fps'") { put("fps", 0); put("out", "x.avi") }
        refused("'seconds' must be a positive number") { put("seconds", 0); put("out", "x.avi") }
        refused("'from' must be 0 or more") { put("from", -1); put("out", "x.avi") }
        refused("must be after 'from'") { put("from", 3); put("to", 2); put("out", "x.avi") }
        refused("after the end of the play") { put("seconds", 2); put("to", 5); put("out", "x.avi") }
        refused("At most 180 s") { put("seconds", 200); put("out", "x.avi") }
        refused("shorter than one video frame") { put("from", 1); put("to", 1.01); put("out", "x.avi") }
        refused("'preset' must be share or smooth or small") { put("preset", "huge"); put("out", "x.avi") }
        refused("'camera' must be game or recorded") { put("camera", "drone"); put("out", "x.avi") }
        refused("Scene 'Nowhere' not found") { put("scene", "Nowhere"); put("out", "x.avi") }
    }

    @Test
    fun Range_StartsAtTheFirstRecordedFrame_AndKeepsItsLength() {
        val dt = 1f / 60f
        val whole = ReplayRange.of(0.0, 1.0, dt)
        assertEquals(dt.toDouble(), whole.start, 1e-9)
        assertEquals(1.0, whole.seconds, 1e-9)
        val played = whole.framesToRecord(dt, fps = 30) * dt.toDouble()
        val slowestSample = 1.0 / 30 + dt
        assertTrue(played - slowestSample >= whole.end - 1e-6, "the last recorded sample is past the out mark")
        assertEquals(ReplayRange(0.5, 1.5), ReplayRange.of(0.5, 1.5, dt))
    }

    @Test
    fun Progress_IsLoggedInSteps_PerPhase() {
        val lines = ArrayList<String>()
        val progress = SteppedReplayProgress(steps = 2) { lines += it }
        (1..100).forEach { progress.report(ReplayPhase.SOUND, it, 100) }
        (1..3).forEach { progress.report(ReplayPhase.VIDEO, it, 3) }
        assertEquals(
            listOf(
                "Replay export, sound: 50 % (50 of 100 frames)", "Replay export, sound: 100 % (100 of 100 frames)",
                "Replay export, video: 50 % (2 of 3 frames)", "Replay export, video: 100 % (3 of 3 frames)",
            ),
            lines,
        )
    }
}
