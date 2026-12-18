package com.pafoid.skate.android.game

import com.pafoid.skate.engine.input.ViewRect
import com.pafoid.skate.engine.launcher.GameLoop
import com.pafoid.skate.engine.launcher.GameView
import com.pafoid.skate.engine.platform.host.HostApp
import com.pafoid.skate.engine.platform.host.PlatformHost
import com.pafoid.skate.engine.platform.host.SurfaceSize
import com.pafoid.skate.engine.project.AspectMode
import com.pafoid.skate.engine.project.DisplaySettings
import com.pafoid.skate.engine.render.rhi.BlitMask
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiCommandList
import com.pafoid.skate.engine.render.rhi.RhiPipeline
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.RhiTimer
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.rhi.ShaderParams
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/** The player's present path (EngineGame's GameLoop target): a FIXED project letterboxes on a phone's wide screen. */
class FramePresenterTest {
    private val fixed169 = DisplaySettings(AspectMode.FIXED, 16f / 9f, "#204060")

    @Test
    fun fixed169_onAWidePhone_clearsTheBarsThenBlitsIntoTheLetterboxRect() {
        val run = runFrame(fixed169, SurfaceSize(2400, 1080))

        // 1080 * 16/9 = 1920 wide, centred: (2400 - 1920) / 2 = 240 on each side
        val view = IntRect(240, 0, 1920, 1080)
        assertEquals(1920 to 1080, run.frameSize)
        assertEquals(
            listOf(
                "beginPass target=null viewport=${IntRect(0, 0, 2400, 1080)} clear=[0.1255, 0.2510, 0.3765, 1.0000]",
                "endPass",
                "blit 1920x1080 -> null dst=$view LINEAR",
            ),
            run.commands.calls,
        )
        assertEquals(ViewRect(240f, 0f, 1920f, 1080f), run.pointerRect)
    }

    @Test
    fun fixed169_onATallSurface_barsAreAboveAndBelow() {
        val run = runFrame(fixed169, SurfaceSize(1080, 1080))

        // 1080 / (16/9) = 607.5 -> 608 high, centred: (1080 - 608) / 2 = 236 from the bottom
        val view = IntRect(0, 236, 1080, 608)
        assertEquals("blit 1080x608 -> null dst=$view LINEAR", run.commands.calls.last())
        assertEquals(3, run.commands.calls.size)
        // Pointer rect is top-left origin: 1080 - 236 - 608 = 236 from the top
        assertEquals(ViewRect(0f, 236f, 1080f, 608f), run.pointerRect)
    }

    @Test
    fun adaptive_blitsTheWholeSurfaceWithoutAClear() {
        val run = runFrame(DisplaySettings(), SurfaceSize(2400, 1080))

        assertEquals(listOf("blit 2400x1080 -> null dst=${IntRect(0, 0, 2400, 1080)} LINEAR"), run.commands.calls)
    }

    /**
     * The present before letterboxing, for an ADAPTIVE project (the Feature Showcase): every frame one LINEAR blit of the
     * whole scene frame to the back buffer at its own size, never a pass on the back buffer; the pointer rect was the
     * whole pointer area.
     */
    @Test
    fun adaptive_presentsEveryFrameExactlyAsBefore_throughARotation() {
        val surfaces = listOf(SurfaceSize(2400, 1080), SurfaceSize(2400, 1080), SurfaceSize(1080, 2400))
        val run = runFrames(DisplaySettings(), surfaces)

        var before = IntRect(0, 0, 0, 0)
        val expected = surfaces.map { surface ->
            before = GameView.presentRect(surface.width, surface.height, before)
            "blit ${surface.width}x${surface.height} -> null dst=$before LINEAR"
        }
        assertEquals(expected, run.commands.calls)
        assertEquals(ViewRect(0f, 0f, 1080f, 2400f), run.pointerRect)
    }

    @Test
    fun fixed169_onASurfaceOfThatAspect_hasNoBars() {
        val run = runFrame(fixed169, SurfaceSize(1920, 1080))

        assertEquals(listOf("blit 1920x1080 -> null dst=${IntRect(0, 0, 1920, 1080)} LINEAR"), run.commands.calls)
    }

    @Test
    fun aMinimisedSurface_presentsWithoutAClear() {
        val commands = RecordingCommands()
        FramePresenter(fixed169).present(commands, FakeTarget(1920, 1080), IntRect(0, 0, 0, 0), IntRect(0, 0, 0, 0))

        assertEquals(listOf("blit 1920x1080 -> null dst=${IntRect(0, 0, 1920, 1080)} LINEAR"), commands.calls)
    }

    private class Run(val commands: RecordingCommands, val frameSize: Pair<Int, Int>, val pointerRect: ViewRect)

    /** Frames of the GameLoop EngineGame runs, its target presenting as EngineGame's does. */
    private fun runFrame(display: DisplaySettings, surface: SurfaceSize) = runFrames(display, listOf(surface))

    private fun runFrames(display: DisplaySettings, surfaces: List<SurfaceSize>): Run {
        val commands = RecordingCommands()
        val frame = FakeTarget(1, 1)
        val presenter = FramePresenter(display)
        var pointerRect = ViewRect()
        val target = object : GameLoop.Target {
            override fun setPointerArea(width: Int, height: Int) = error("the player sets the pointer rect")
            override fun setPointerRect(rect: ViewRect) { pointerRect = rect }
            override fun framebufferSize() = frame.width to frame.height
            override fun resizeFramebuffer(width: Int, height: Int) = frame.resize(width, height)
            override fun update(dt: Float) = Unit
            override fun present() = error("the player presents with the window and view rects")
            override fun present(window: IntRect, view: IntRect) = presenter.present(commands, frame, window, view)
            override fun frameDone() = Unit
            override var pauseMenuOpen = false
            override fun shutdown() = Unit
        }
        val host = FakeHost(surfaces.first())
        val loop = GameLoop(host, target, display)
        for (surface in surfaces) {
            host.surface = surface
            loop.frame(1f / 60f)
        }
        return Run(commands, frame.width to frame.height, pointerRect)
    }

    private class FakeHost(var surface: SurfaceSize) : PlatformHost {
        override fun time() = 0.0
        override fun surfaceSize() = surface
        override fun pointerAreaSize() = surface
        override fun run(app: HostApp) = Unit
        override fun requestClose() = Unit
    }

    private class FakeTarget(override var width: Int, override var height: Int) : RhiRenderTarget {
        override val desc: RenderTargetDesc get() = error("unused")
        override fun resize(width: Int, height: Int) {
            this.width = width
            this.height = height
        }
        override fun colorTexture(index: Int): RhiTexture = error("unused")
        override fun depthTexture(): RhiTexture? = null
        override fun close() = Unit
    }

    private class RecordingCommands : RhiCommandList {
        val calls = mutableListOf<String>()

        override fun beginPass(target: RhiRenderTarget?, layer: Int, clear: ClearValues?, viewport: IntRect?) {
            val rgba = clear?.color?.joinToString(prefix = "[", postfix = "]") { "%.4f".format(Locale.ROOT, it) }
            calls += "beginPass target=$target viewport=$viewport clear=$rgba"
        }

        override fun endPass() {
            calls += "endPass"
        }

        override fun blit(
            src: RhiRenderTarget,
            dst: RhiRenderTarget?,
            srcRect: IntRect?,
            dstRect: IntRect?,
            filter: Filter,
            mask: BlitMask,
        ) {
            calls += "blit ${src.width}x${src.height} -> $dst dst=$dstRect $filter"
        }

        override fun setPipeline(pipeline: RhiPipeline) = error("unexpected")
        override fun setVertexInput(input: RhiVertexInput) = error("unexpected")
        override fun setTexture(slot: Int, texture: RhiTexture?) = error("unexpected")
        override fun setScissor(rect: IntRect?) = error("unexpected")
        override fun draw(vertexCount: Int, firstVertex: Int, instances: Int) = error("unexpected")
        override fun drawIndexed(indexCount: Int, firstIndex: Int, instances: Int) = error("unexpected")
        override fun beginTimer(timer: RhiTimer) = error("unexpected")
        override fun endTimer(timer: RhiTimer) = error("unexpected")
        override fun setParams(params: ShaderParams) = error("unexpected")
        override fun setUniformBuffer(binding: Int, buffer: RhiBuffer, offset: Long, size: Long) = error("unexpected")
    }
}
