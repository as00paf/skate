package com.pafoid.skate.engine.render.replay

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.audio.replay.WavWriter
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.replay.ReplayPlayback
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.gameplay.replay.ReplayComponent
import com.pafoid.skate.engine.gameplay.replay.SceneReplaySystem
import com.pafoid.skate.engine.render.RuntimeMeshPool
import com.pafoid.skate.engine.render.capture.CaptureCamera
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.RhiBackend
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
import com.pafoid.skate.engine.render.video.AviFile
import com.pafoid.skate.engine.render.video.Mp4File
import com.pafoid.skate.engine.render.video.VideoEncoder
import com.pafoid.skate.engine.render.video.VideoEncoders
import com.pafoid.skate.engine.render.video.VideoFrameFormat
import com.pafoid.skate.engine.render.video.VideoPreset
import com.pafoid.skate.engine.render.video.VideoSpec
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.lwjgl.glfw.GLFW.GLFW_CLIENT_API
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR
import org.lwjgl.glfw.GLFW.GLFW_FALSE
import org.lwjgl.glfw.GLFW.GLFW_NO_API
import org.lwjgl.glfw.GLFW.GLFW_VISIBLE
import org.lwjgl.glfw.GLFW.glfwCreateWindow
import org.lwjgl.glfw.GLFW.glfwDefaultWindowHints
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import org.lwjgl.glfw.GLFW.glfwInit
import org.lwjgl.glfw.GLFW.glfwMakeContextCurrent
import org.lwjgl.glfw.GLFW.glfwWindowHint
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.tan
import kotlin.time.measureTimedValue

@GpuTest
class ReplayExportGpuTest {
    private class Slide(private val cube: Transform) : System() {
        var time = 0f
        override fun update(dt: Float) {
            time += dt
            cube.translation.x = cubeX(time)
        }
    }

    private class Stage(val engine: Engine, val device: RhiDevice, val cube: Transform, val playback: ReplayPlayback)

    private val out = File("build/ren133").apply { mkdirs() }
    private val camera = CaptureCamera.Free.lookingAt(Vector3f(0f, 1f, DISTANCE), Vector3f(0f, 1f, 0f), FOV)

    @Test
    fun Export_WritesTheReplayedCubePositions_WithSound_AndPutsTheGameBack() = onStage { stage ->
        val live = stage.cube.translation.x
        val wav = File(out, "tone.wav")
        WavWriter(wav, 48_000).use { it.write(FloatArray(96_000) { i -> sin(i / 2 * 0.05f) * 0.5f }, 48_000) }
        stage.playback.inMark = stage.playback.startTime + 0.25
        stage.playback.outMark = stage.playback.inMark + FRAMES.toDouble() / FPS
        val inTime = stage.playback.inMark
        val request = request(stage, "replay", wav)
        val progress = ArrayList<Int>()
        val result = ReplayExporter(stage.engine).export(request, encoder()) { done, total ->
            assertEquals(FRAMES, total)
            progress.add(done)
        }

        assertFalse(result.cancelled)
        assertEquals(FRAMES, result.frames)
        assertEquals(FRAMES, progress.last())
        assertNull(stage.engine.sceneManager.currentScene?.replay)
        assertEquals(GAME_W to GAME_H, stage.engine.renderer.frameBuffer.let { it.width to it.height })
        assertNull(stage.engine.renderer.capture)
        stage.engine.update(0f)
        assertEquals(live, stage.cube.translation.x, 1e-5f, "the live cube is back")

        val avi = AviFile(result.file)
        assertEquals(listOf(W, H, FPS, FRAMES), listOf(avi.width, avi.height, avi.fps, avi.frameCount))
        assertTrue(avi.indexMatches)
        assertEquals(48_000 * FRAMES / FPS, avi.audioSamples)
        for ((k, jpeg) in avi.frames.withIndex()) {
            val image = ImageIO.read(ByteArrayInputStream(jpeg))
            ImageIO.write(image, "png", File(out, "frame-$k.png"))
            val expected = pixelX(cubeX((inTime + k.toDouble() / FPS).toFloat()))
            val (x, y) = redCentre(image)
            println("frame %d: cube at %.1f, %.1f, expected x %.1f".format(k, x, y, expected))
            assertTrue(abs(x - expected) < 6f, "frame $k: cube at $x, expected $expected")
            assertTrue(abs(y - CUBE_ROW) < 12f, "frame $k: cube at row $y, expected $CUBE_ROW from the top")
        }
        assertTrue(abs(pixelX(live) - pixelX(cubeX(inTime.toFloat()))) > 60f, "the live cube stands elsewhere")
    }

    @Test
    fun Export_ThroughFfmpeg_IsAnMp4WithPictureAndSound() = onStage { stage ->
        val encoder = VideoEncoders.create("mp4")
        assumeTrue(encoder != null, "no FFmpeg build with an H.264 encoder on this machine")
        val wav = File(out, "tone-mp4.wav")
        WavWriter(wav, 48_000).use { it.write(FloatArray(96_000) { i -> sin(i / 2 * 0.05f) * 0.5f }, 48_000) }
        stage.playback.inMark = stage.playback.startTime + 0.25
        stage.playback.outMark = stage.playback.inMark + 1.0
        val part = File(out, "replay.mp4.part")
        val request = ReplayExportRequest(stage.playback, VideoPreset.SHARE.spec(part, wav), camera)
        val (result, time) = measureTimedValue {
            ReplayExporter(stage.engine).export(request, requireNotNull(encoder))
        }
        println("30 frames at 1080p in $time, ${part.length()} bytes")
        assertEquals(30, result.frames)

        val mp4 = Mp4File(result.file)
        assertTrue(mp4.order.indexOf("moov") < mp4.order.indexOf("mdat"), "${mp4.order}")
        assertEquals(listOf("avc1", "mp4a"), mp4.tracks.map { it.codec })
        val (picture, sound) = mp4.tracks
        assertEquals(listOf(1920, 1080, 30), listOf(picture.width, picture.height, picture.samples))
        assertEquals(1.0, picture.seconds, 0.01)
        assertEquals(1.0, sound.seconds, 0.05)
        assertEquals(listOf(1, 1, 1), mp4.colour, "BT.709")
        result.file.copyTo(File(out, "replay.mp4"), overwrite = true)
        part.delete()
    }

    @Test
    fun Export_ToAnNv12Encoder_GivesItTheConvertedFrames() = onStage { stage ->
        stage.playback.inMark = stage.playback.startTime + 0.25
        stage.playback.outMark = stage.playback.inMark + FRAMES.toDouble() / FPS
        val frames = ArrayList<ByteArray>()
        val encoder = object : VideoEncoder {
            override val fileExtension = "nv12"
            override val frameFormat = VideoFrameFormat.NV12
            override fun open(spec: VideoSpec) = Unit
            override fun writeFrame(frame: ByteBuffer) {
                frames += ByteArray(frame.remaining()).also(frame::get)
            }
            override fun finish() = Unit
            override fun cancel() = Unit
        }
        val inTime = stage.playback.inMark
        ReplayExporter(stage.engine).export(request(stage, "nv12"), encoder)

        assertEquals(List(FRAMES) { W * H / 2 * 3 }, frames.map { it.size })
        File(out, "frames.nv12").writeBytes(frames.reduce(ByteArray::plus))
        for ((k, frame) in frames.withIndex()) {
            val red = (0 until W * H / 4).filter { frame[W * H + it * 2 + 1].toInt() and 255 > RED_CR }
            assertTrue(red.size > 100, "frame $k: only ${red.size} red samples")
            val x = red.map { it % (W / 2) * 2 }.average()
            val y = red.map { it / (W / 2) * 2 }.average()
            assertEquals(pixelX(cubeX((inTime + k.toDouble() / FPS).toFloat())).toDouble(), x, 6.0, "frame $k column")
            assertEquals(CUBE_ROW.toDouble(), y, 12.0, "frame $k row from the top")
        }
    }

    @Test
    fun CancelledAndFailedExports_LeaveNoFile_AndTheGameAsItWas() = onStage { stage ->
        val request = request(stage, "cancelled")
        val inner = encoder()
        val slow = object : VideoEncoder by inner {
            override fun writeFrame(frame: ByteBuffer) = inner.writeFrame(frame).also { Thread.sleep(60) }
        }
        val cancelled = ReplayExporter(stage.engine).export(request, slow) { _, _ -> false }
        assertTrue(cancelled.cancelled)
        assertFalse(cancelled.file.exists())
        assertNull(stage.engine.sceneManager.currentScene?.replay)

        val export = ReplayExporter(stage.engine).start(request, encoder())
        assertTrue(export.step(0))
        stage.engine.sceneManager.currentScene?.replay = null
        stage.engine.update(0f)
        export.cancel()
        assertTrue(export.isDone)
        assertFalse(request.video.file.exists())

        val nowhere = request.copy(video = request.video.copy(file = File(out, "missing/dir/x.avi")))
        assertThrows<IOException> { ReplayExporter(stage.engine).export(nowhere, encoder()) }
        assertEquals(GAME_W, stage.engine.renderer.frameBuffer.width)
        assertNull(stage.engine.renderer.capture)
    }

    @Test
    fun BackendWithoutAsyncReadback_RefusesTheExport() = onStage { stage ->
        val limited = object : RhiDevice by stage.device {
            override val caps = stage.device.caps.copy(backend = "Vulkan", asyncReadback = false)
        }
        val error = assertThrows<UnsupportedOperationException> {
            ReplayExporter(stage.engine) { limited }.start(request(stage, "vulkan"), encoder())
        }
        assertTrue("Vulkan" in error.message.orEmpty(), error.message)
        assertNull(stage.engine.sceneManager.currentScene?.replay)
    }

    private fun encoder() = checkNotNull(VideoEncoders.create("avi")) { "no encoder on desktop" }

    private fun request(stage: Stage, name: String, wav: File? = null) =
        ReplayExportRequest(stage.playback, VideoSpec(W, H, FPS, File(out, "$name.avi"), wav), camera)

    private fun onStage(test: (Stage) -> Unit) {
        assumeTrue(glfwInit(), "no GLFW")
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        val vulkan = RhiBackend.selected() == RhiBackend.VULKAN
        if (vulkan) {
            glfwWindowHint(GLFW_CLIENT_API, GLFW_NO_API)
        } else {
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        }
        val window = glfwCreateWindow(64, 64, "export", 0, 0)
        check(window != 0L) { "no window" }
        if (!vulkan) glfwMakeContextCurrent(window)
        val validationErrors = VulkanDevice.validationErrors
        val device = if (vulkan) VulkanDevice.create(window, validation = true) else OpenGlDevice.create()
        val engine = Engine()
        try {
            if (device is VulkanDevice) assertTrue(device.validation, "no Vulkan validation layer")
            engine.start(window, device)
            engine.resizeFrameBuffer(GAME_W, GAME_H)
            val cube = Transform(Vector3f(0f, 1f, 0f))
            engine.systemManager.addSystem(Slide(cube))
            val scene = SceneSun.addDefaults(Scene("Export"))
            scene.addComponent(ReplayComponent(seconds = 5f, recordRate = 60f))
            engine.sceneManager.openScene(scene)
            scene.addChild(redPanel(cube))
            engine.runtimePlaying = true
            scene.isRunning = true
            repeat(90) { engine.update(1f / 60f) }
            val recording = checkNotNull(engine.systemManager.getSystem<SceneReplaySystem>())
            test(Stage(engine, device, cube, checkNotNull(recording.playback()) { "nothing recorded" }))
        } finally {
            runCatching { engine.destroy() }
            runCatching { device.close() }
            glfwDestroyWindow(window)
        }
        assertEquals(validationErrors, VulkanDevice.validationErrors, "Vulkan validation errors")
    }

    private fun redPanel(at: Transform): GameObject {
        val pool = RuntimeMeshPool.shared
        val material = Material(baseColor = Vector4f(1f, 0.03f, 0.03f, 1f), roughnessFactor = 0.9f)
        val part = pool.upload(FACE, NORMALS, FloatArray(8), intArrayOf(0, 1, 2, 0, 2, 3), material)
        return GameObject("Cube").addComponent(at).addComponent(RenderComponent(pool.model(listOf(part))))
    }

    private fun redCentre(image: BufferedImage): Pair<Float, Float> {
        var n = 0
        var x = 0L
        var y = 0L
        for (row in 0 until image.height) for (column in 0 until image.width) {
            val c = image.getRGB(column, row)
            val r = c shr 16 and 255
            if (r > (c shr 8 and 255) + 60 && r > (c and 255) + 60) {
                n++
                x += column
                y += row
            }
        }
        assertTrue(n > 300, "only $n red pixels")
        return x.toFloat() / n to y.toFloat() / n
    }

    private companion object {
        const val W = 640
        const val H = 360
        const val GAME_W = 320
        const val GAME_H = 240
        const val FPS = 10
        const val FRAMES = 10
        const val FOV = 60f
        const val DISTANCE = 6f
        const val RED_CR = 170
        const val LIFT = 0.6f
        val PIXELS_PER_METRE = H / 2f / (DISTANCE * tan(FOV / 2f * PI.toFloat() / 180f))
        val CUBE_ROW = H / 2f - LIFT * PIXELS_PER_METRE
        val FACE = floatArrayOf(-0.4f, 0.2f, 0f, 0.4f, 0.2f, 0f, 0.4f, 1f, 0f, -0.4f, 1f, 0f)
        val NORMALS = FloatArray(12) { if (it % 3 == 2) 1f else 0f }

        fun cubeX(time: Float): Float = 3f * sin(time * 2.5f)

        fun pixelX(x: Float): Float = W / 2f + x * PIXELS_PER_METRE
    }
}
