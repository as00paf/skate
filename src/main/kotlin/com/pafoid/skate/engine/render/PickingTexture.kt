package com.pafoid.skate.engine.render

import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.Wrap
import com.pafoid.skate.engine.utils.EntityIdEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * RGBA8 colour plus depth. `picking_id.glsl` writes the encoded id's low, middle and high bytes in R, G and B, so the
 * target needs no float color buffer and reads back exactly on every backend (GL ES 3.0 included).
 */
class PickingTexture(
    width: Int,
    height: Int,
    private val device: () -> RhiDevice = RhiContext::require,
) {
    var width: Int = width
        private set
    var height: Int = height
        private set

    val target: RhiRenderTarget = device().createRenderTarget(desc(width, height))

    private val pixel: ByteBuffer = ByteBuffer.allocateDirect(FORMAT.bytesPerPixel).order(ByteOrder.nativeOrder())

    fun resize(width: Int, height: Int) {
        if (this.width == width && this.height == height) return
        this.width = width
        this.height = height
        target.resize(width, height)
    }

    /** Bottom-left origin; waits for the GPU. */
    fun readPixel(x: Int, y: Int): Int {
        pixel.clear()
        device().readPixels(target, 0, IntRect(x, y, 1, 1), FORMAT, pixel)
        return decode(pixel.get(0), pixel.get(1), pixel.get(2))
    }

    fun destroy() = target.close()

    companion object {
        val FORMAT = PixelFormat.RGBA8

        /** The inverse of `encodePickId` in `picking_id.glsl`; a cleared texel (all zero) is no entity. */
        fun decode(low: Byte, middle: Byte, high: Byte): Int {
            val encoded = (low.toInt() and 0xFF) or ((middle.toInt() and 0xFF) shl 8) or ((high.toInt() and 0xFF) shl 16)
            return EntityIdEncoder.decode(encoded.toFloat())
        }

        fun desc(width: Int, height: Int) = RenderTargetDesc(
            width, height,
            colors = listOf(FORMAT),
            depth = PixelFormat.DEPTH32F,
            colorSampler = SamplerDesc(Filter.NEAREST, Filter.NEAREST, Wrap.REPEAT),
        )
    }
}
