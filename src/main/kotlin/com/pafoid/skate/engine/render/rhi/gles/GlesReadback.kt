package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.PixelFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** GL ES only guarantees RGBA byte or RGBA float reads; [pack] converts them to the GL 3.3 backend's layouts. */
internal object GlesReadback {
    class Read(val format: Int, val type: Int, val bytesPerPixel: Int, val direct: Boolean)

    private val RGBA_BYTES_DIRECT = Read(Gles.RGBA, Gles.UNSIGNED_BYTE, 4, direct = true)
    private val RGBA_BYTES = Read(Gles.RGBA, Gles.UNSIGNED_BYTE, 4, direct = false)
    private val RGBA_FLOATS = Read(Gles.RGBA, Gles.FLOAT, 16, direct = false)

    /** [stored]: the attachment's internal format; a float target stored as RGBA8 reads bytes, [pack] widens them. */
    fun of(format: PixelFormat, stored: Int): Read =
        if ((format == PixelFormat.RGBA16F || format == PixelFormat.RGB32F) && stored == Gles.RGBA8) RGBA_BYTES else of(format)

    fun of(format: PixelFormat): Read = when (format) {
        PixelFormat.RGBA8, PixelFormat.SRGBA8, PixelFormat.COMPRESSED_RGBA, PixelFormat.COMPRESSED_SRGBA -> RGBA_BYTES_DIRECT
        PixelFormat.R8, PixelFormat.RGB8 -> RGBA_BYTES
        PixelFormat.RGB32F, PixelFormat.RGBA16F -> RGBA_FLOATS
        PixelFormat.DEPTH32F -> throw IllegalArgumentException("readPixels reads color attachments")
    }

    /** Bytes are copied as read, so floats stay in native order whatever [out]'s order. */
    fun pack(format: PixelFormat, read: ByteBuffer, pixels: Int, out: ByteBuffer, from: Read = of(format)) {
        val base = out.position()
        if (from === RGBA_BYTES && (format == PixelFormat.RGBA16F || format == PixelFormat.RGB32F)) {
            widen(read, if (format == PixelFormat.RGB32F) 3 else 4, pixels, out, base)
            return
        }
        when (format) {
            PixelFormat.R8 -> copy(read, 4, 1, pixels, out, base)
            PixelFormat.RGB8 -> copy(read, 4, 3, pixels, out, base)
            PixelFormat.RGB32F -> copy(read, 16, 12, pixels, out, base)
            PixelFormat.RGBA16F -> copy(read, 16, 16, pixels, out, base)
            else -> throw IllegalArgumentException("$format is read directly")
        }
    }

    /** RGBA bytes to native-order floats in 0..1, [channels] per pixel. */
    private fun widen(read: ByteBuffer, channels: Int, pixels: Int, out: ByteBuffer, base: Int) {
        val order = out.order()
        out.order(ByteOrder.nativeOrder())
        for (p in 0 until pixels) for (c in 0 until channels) {
            out.putFloat(base + (p * channels + c) * 4, (read.get(p * 4 + c).toInt() and 0xFF) / 255f)
        }
        out.order(order)
    }

    private fun copy(read: ByteBuffer, stride: Int, keep: Int, pixels: Int, out: ByteBuffer, base: Int) {
        for (p in 0 until pixels) for (b in 0 until keep) out.put(base + p * keep + b, read.get(p * stride + b))
    }
}
