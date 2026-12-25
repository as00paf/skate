package com.pafoid.skate.engine.render.video

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.render.renderer.ScreenQuad
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiReadback
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.state.PipelineStates

/**
 * Turns frames into [VideoFrameFormat.NV12] on the GPU, so only 1.5 bytes a pixel are read back and the encoder has
 * nothing to convert. [shader] is `video_nv12.glsl`.
 */
class Nv12Converter(private val device: RhiDevice, private val shader: () -> Shader) : AutoCloseable {
    private val quad = ScreenQuad { device }
    private val pipelines = PipelineCache(PipelineStates.FULLSCREEN) { device }
    private var picture: RhiRenderTarget? = null

    /** Starts reading [frame] (an even width and height, stored bottom row first), converted, outside a pass. */
    fun read(frame: RhiTexture): RhiReadback {
        val target = pictureFor(frame.desc.width, frame.desc.height)
        draw(frame, target)
        return device.readPixelsAsync(target, 0, IntRect(0, 0, target.width, target.height), PixelFormat.R8)
    }

    private fun pictureFor(width: Int, height: Int): RhiRenderTarget {
        val rows = pictureRows(height)
        val target = picture ?: device.createRenderTarget(
            RenderTargetDesc(width, rows, colors = listOf(PixelFormat.R8), depth = null),
        ).also { picture = it }
        if (target.width != width || target.height != rows) target.resize(width, rows)
        return target
    }

    private fun draw(frame: RhiTexture, target: RhiRenderTarget) {
        val program = shader()
        val input = quad.get()
        val pipeline = checkNotNull(pipelines.get(program, input.layout)) { "The NV12 shader was destroyed" }
        val cmd = device.commandList()
        cmd.beginPass(target)
        cmd.setScissor(null)
        program.uploadInt("uFrame", 0)
        cmd.setTexture(0, frame)
        cmd.setPipeline(pipeline)
        cmd.setVertexInput(input)
        cmd.draw(ScreenQuad.VERTICES)
        cmd.endPass()
        cmd.setTexture(0, null)
    }

    override fun close() {
        picture?.close()
        picture = null
        quad.destroy()
        pipelines.close()
    }

    companion object {
        /** Rows of the byte-per-pixel target a frame of [height] rows converts into. */
        fun pictureRows(height: Int): Int = height / 2 * 3
    }
}
