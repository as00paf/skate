package com.pafoid.skate.android

import android.util.Log
import android.view.WindowManager
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pafoid.skate.android.game.EngineGame
import com.pafoid.skate.android.host.AndroidPlatformHost
import com.pafoid.skate.engine.platform.host.HostApp
import com.pafoid.skate.engine.render.rhi.AttributeType
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.CullMode
import com.pafoid.skate.engine.render.rhi.DepthState
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PipelineState
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.ShaderDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.VertexAttribute
import com.pafoid.skate.engine.render.rhi.VertexBinding
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import com.pafoid.skate.engine.render.rhi.gles.GlesDevice
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The player activity with a game that draws a known texture into a target and presents it to the window: the frames
 * come, stop in the background and keep the scene after a resume, a trip through the stopped state (the window goes
 * away) and a context loss; back reaches the game; closing the activity closes the game with its device.
 */
@RunWith(AndroidJUnit4::class)
class PlayerActivityTest {
    private val record = Record()
    private lateinit var scenario: ActivityScenario<PlayerActivity>

    @Before
    fun setUp() {
        PlayerActivity.gameFactory = { TestGame(record) }
        ScreenAwake.wake()
        scenario = ActivityScenario.launch(PlayerActivity::class.java)
    }

    @After
    fun tearDown() {
        runCatching { scenario.close() }
        PlayerActivity.gameFactory = { EngineGame() }
    }

    @Test
    fun theGame_rendersItsScene_andKeepsItThroughPauseStopAndContextLoss() {
        val first = record.awaitFrames()
        Log.i(PlayerActivity.TAG, "Player test on ${record.backend}, window ${first.width}x${first.height}")
        assertArrayEquals("the target shows the texture", EXPECTED, first.target)
        assertArrayEquals("the window shows the target", EXPECTED.copyOfRange(CENTRE * 4, CENTRE * 4 + 4), first.centre)

        scenario.moveToState(Lifecycle.State.STARTED)
        record.await("paused") { "paused" in record.calls }
        val pausedAt = record.frames
        Thread.sleep(200)
        assertEquals("no frames while paused", pausedAt, record.frames)
        scenario.moveToState(Lifecycle.State.RESUMED)
        assertFrameKept(record.awaitFrames(), "after a pause")

        scenario.moveToState(Lifecycle.State.CREATED)
        record.await("stopped") { record.calls.count { it == "paused" } == 2 }
        scenario.moveToState(Lifecycle.State.RESUMED)
        assertFrameKept(record.awaitFrames(), "after a stop (new window)")

        scenario.onActivity { it.host.loseContext() }
        record.await("restored") { record.calls.contains("restored") }
        assertFrameKept(record.awaitFrames(), "after a context loss")
        assertEquals(listOf("lost", "restored"), record.calls.filter { it == "lost" || it == "restored" })
    }

    @Test
    fun theScreen_staysOnWhileTheGameIsInFront() {
        record.awaitFrames()
        var flags = 0
        scenario.onActivity { flags = it.window.attributes.flags }
        assertTrue("FLAG_KEEP_SCREEN_ON", flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0)
    }

    @Test
    fun back_reachesTheGame() {
        record.awaitFrames()
        // An injected KEYCODE_BACK is routed by the system's predictive back, which the emulator did not deliver
        // under instrumentation; the callback the activity registers is what the system calls
        scenario.onActivity { it.back.onBackInvoked() }
        record.await("back") { "back" in record.calls }
    }

    @Test
    fun closing_closesTheGameWithItsDevice() {
        record.awaitFrames()
        runCatching { scenario.close() }
        record.await("closing") { "closing" in record.calls }
        assertTrue("the device was closed", record.deviceClosed)
    }

    private fun assertFrameKept(frame: Frame, `when`: String) {
        assertArrayEquals("the target $`when`", EXPECTED, frame.target)
        assertArrayEquals("the window $`when`", EXPECTED.copyOfRange(CENTRE * 4, CENTRE * 4 + 4), frame.centre)
    }

    class Frame(val target: ByteArray, val centre: ByteArray, val width: Int, val height: Int)

    class Record {
        val calls = CopyOnWriteArrayList<String>()

        @Volatile
        var frames = 0

        @Volatile
        var last: Frame? = null

        @Volatile
        var backend = ""

        @Volatile
        var deviceClosed = false

        /** The frame a few frames from now. */
        fun awaitFrames(count: Int = 3): Frame {
            val from = frames
            await("$count frames after $from") { frames >= from + count }
            return checkNotNull(last)
        }

        fun await(what: String, condition: () -> Boolean) {
            val end = System.nanoTime() + 60_000_000_000L // a cold emulator verifies classes slowly
            while (!condition()) {
                check(System.nanoTime() < end) { "timed out waiting for $what (calls: $calls, frames: $frames)" }
                Thread.sleep(10)
            }
        }
    }

    private class TestGame(private val record: Record) : PlayerGame {
        override fun run(host: AndroidPlatformHost, files: PlayerFiles) {
            val device = host.createGlesDevice()
            val rebuild = checkNotNull(host.graphics)
            host.graphics = object : AndroidPlatformHost.Graphics {
                override fun contextLost() {
                    record.calls += "lost"
                    rebuild.contextLost()
                }

                override fun contextRestored() {
                    rebuild.contextRestored()
                    record.calls += "restored"
                }
            }
            record.backend = "${device.caps.backend} (${device.caps.version})"
            val scene = Scene(device)
            host.run(object : HostApp {
                override fun frame(dt: Float) {
                    val size = host.surfaceSize()
                    record.last = scene.render(size.width, size.height)
                    record.frames++
                }

                override fun paused() {
                    record.calls += "paused"
                }

                override fun resumed() {
                    record.calls += "resumed"
                }

                override fun backPressed() {
                    record.calls += "back"
                }

                override fun closing() {
                    scene.close()
                    device.close()
                    RhiContext.device = null
                    record.deviceClosed = true
                    record.calls += "closing"
                }
            })
        }
    }

    /** Draws the texture into an RGBA8 target, then blits it to the whole window. */
    private class Scene(private val device: GlesDevice) {
        private val texture = device.createTexture(
            TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, S, S, sampler = SamplerDesc(Filter.NEAREST, Filter.NEAREST)),
        ).also { it.upload(0, 0, ByteBuffer.allocateDirect(EXPECTED.size).order(ByteOrder.nativeOrder()).put(EXPECTED).flip() as ByteBuffer) }
        private val quad = device.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, 1f))
        private val indices = device.createBuffer(BufferUsage.INDEX, BufferUpdate.STATIC, intArrayOf(0, 1, 2, 2, 3, 0))
        private val layout = device.createVertexLayout(VertexLayoutDesc(listOf(VertexBinding(8, listOf(VertexAttribute(0, AttributeType.VEC2, 0))))))
        private val input = device.createVertexInput(layout, listOf(quad), indices)
        private val shader = device.createShader(ShaderDesc("player-test", VERTEX, FRAGMENT)).also { it.parameters().set("uTexture", 0) }
        private val pipeline = device.createPipeline(PipelineState(depth = DepthState.DISABLED, cull = CullMode.NONE).desc(shader, layout))
        private val target = device.createRenderTarget(RenderTargetDesc(S, S, depth = null))
        private val pixels = ByteBuffer.allocateDirect(S * S * 4)
        private val centre = ByteBuffer.allocateDirect(4)

        fun render(width: Int, height: Int): Frame {
            device.beginFrame()
            val cmd = device.commandList()
            cmd.beginPass(target, clear = ClearValues(floatArrayOf(0f, 0f, 0f, 1f), 1f))
            cmd.setPipeline(pipeline)
            cmd.setVertexInput(input)
            cmd.setTexture(0, texture)
            cmd.drawIndexed(6)
            cmd.endPass()
            cmd.blit(target, null, dstRect = IntRect(0, 0, width, height))
            pixels.clear()
            device.readPixels(target, 0, IntRect(0, 0, S, S), PixelFormat.RGBA8, pixels)
            centre.clear()
            // Window pixel (w/2, h/2) shows texel (S/2, S/2) of the nearest-filtered blit
            device.readPixels(null, 0, IntRect(width / 2, height / 2, 1, 1), PixelFormat.RGBA8, centre)
            device.endFrame()
            return Frame(ByteArray(S * S * 4).also { pixels.get(it) }, ByteArray(4).also { centre.get(it) }, width, height)
        }

        fun close() = listOf(pipeline, input, quad, indices, shader, texture, target).forEach { it.close() }
    }

    private companion object {
        const val S = 8
        const val CENTRE = (S / 2) * S + S / 2

        /** Opaque, so the window's alpha can't change it. */
        val EXPECTED = ByteArray(S * S * 4) { i -> if (i % 4 == 3) -1 else ((i / 4) * 29 + (i % 4) * 71).toByte() }

        val VERTEX = """
            |#version 330 core
            |layout(location = 0) in vec2 aPos;
            |void main() {
            |    gl_Position = vec4(aPos, 0.0, 1.0);
            |}
            |""".trimMargin()

        val FRAGMENT = """
            |#version 330 core
            |uniform sampler2D uTexture;
            |out vec4 color;
            |void main() {
            |    color = texelFetch(uTexture, ivec2(gl_FragCoord.xy), 0);
            |}
            |""".trimMargin()
    }
}
