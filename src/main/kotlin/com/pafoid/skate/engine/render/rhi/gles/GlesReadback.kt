package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.PixelFormat
import java.nio.ByteBuffer

/**
 * `glReadPixels` on GL ES returns RGBA with unsigned bytes from a normalized attachment and RGBA with floats from a
 * float one; other layouts are optional. [of] picks the read, and [pack] converts it to what the caller asked for,
 * matching the GL 3.3 backend's output (pure, unit-tested).
 */
internal object GlesReadback {
    class Read(val format: Int, val type: Int, val bytesPerPixel: Int, val direct: Boolean)

    private val RGBA_BYTES_DIRECT = Read(Gles.RGBA, Gles.UNSIGNED_BYTE, 4, direct = true)
    private val RGBA_BYTES = Read(Gles.RGBA, Gles.UNSIGNED_BYTE, 4, direct = false)
    private val RGBA_FLOATS = Read(Gles.RGBA, Gles.FLOAT, 16, direct = false)

    fun of(format: PixelFormat): Read = when (format) {
        PixelFormat.RGBA8, PixelFormat.SRGBA8, PixelFormat.COMPRESSED_RGBA, PixelFormat.COMPRESSED_SRGBA -> RGBA_BYTES_DIRECT
        PixelFormat.R8, PixelFormat.RGB8 -> RGBA_BYTES
        PixelFormat.RGB32F, PixelFormat.RGBA16F -> RGBA_FLOATS
        PixelFormat.DEPTH32F -> throw IllegalArgumentException("readPixels reads color attachments")
    }

    /**
     * Writes [pixels] pixels of [read] (RGBA, as [of] chose for [format]) into [out] at its position, as the GL 3.3
     * backend returns [format]: R8 and RGB8 bytes, RGB32F three floats, RGBA16F four floats (GL_FLOAT). Bytes are
     * copied as read, so floats stay in native order whatever [out]'s order.
     */
    fun pack(format: PixelFormat, read: ByteBuffer, pixels: Int, out: ByteBuffer) {
        val base = out.position()
        when (format) {
            PixelFormat.R8 -> copy(read, 4, 1, pixels, out, base)
            PixelFormat.RGB8 -> copy(read, 4, 3, pixels, out, base)
            PixelFormat.RGB32F -> copy(read, 16, 12, pixels, out, base)
            PixelFormat.RGBA16F -> copy(read, 16, 16, pixels, out, base)
            else -> throw IllegalArgumentException("$format is read directly")
        }
    }

    /** The first [keep] bytes of each [stride]-byte pixel of [read], packed into [out] from [base]. */
    private fun copy(read: ByteBuffer, stride: Int, keep: Int, pixels: Int, out: ByteBuffer, base: Int) {
        for (p in 0 until pixels) for (b in 0 until keep) out.put(base + p * keep + b, read.get(p * stride + b))
    }
}
