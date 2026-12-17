package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.glcommon.Gl
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * GL ES only guarantees RGBA byte reads, and RGBA float reads of float attachments with EXT_color_buffer_float (core
 * in 3.2). Without it a half-float or packed-float target is read with the pair the driver names
 * ([implementation]), else with [FALLBACK]. [pack] converts every read to the GL 3.3 backend's layouts.
 */
internal object GlesReadback {
    /** How one channel is stored in the read. */
    enum class Element { BYTE, FLOAT, HALF, PACKED_11_11_10 }

    class Read(
        val format: Int,
        val type: Int,
        val bytesPerPixel: Int,
        val direct: Boolean,
        val element: Element = Element.BYTE,
        val channels: Int = 4,
    )

    private val RGBA_BYTES_DIRECT = Read(Gl.RGBA, Gl.UNSIGNED_BYTE, 4, direct = true)
    private val RGBA_BYTES = Read(Gl.RGBA, Gl.UNSIGNED_BYTE, 4, direct = false)
    private val RGBA_FLOATS = Read(Gl.RGBA, Gl.FLOAT, 16, direct = false, Element.FLOAT)

    // The driver-chosen reads of a float attachment, decoded by [pack]
    private val RGB_FLOATS = Read(Gl.RGB, Gl.FLOAT, 12, direct = false, Element.FLOAT, channels = 3)
    private val RGBA_HALVES = Read(Gl.RGBA, Gl.HALF_FLOAT, 8, direct = false, Element.HALF)
    private val RGBA_HALVES_OES = Read(Gl.RGBA, Gles.HALF_FLOAT_OES, 8, direct = false, Element.HALF)
    private val RGB_HALVES = Read(Gl.RGB, Gl.HALF_FLOAT, 6, direct = false, Element.HALF, channels = 3)
    private val RGB_HALVES_OES = Read(Gl.RGB, Gles.HALF_FLOAT_OES, 6, direct = false, Element.HALF, channels = 3)
    private val RGB_PACKED =
        Read(Gl.RGB, Gl.UNSIGNED_INT_10F_11F_11F_REV, 4, direct = false, Element.PACKED_11_11_10, channels = 3)
    /**
     * The pair EXT_color_buffer_half_float adds to ReadPixels, for a driver that refuses the implementation query (the
     * Android emulator answers GL_INVALID_OPERATION) or names a pair [pack] does not decode.
     */
    val FALLBACK: Read = RGBA_HALVES

    private val IMPLEMENTATION_READS = listOf(RGBA_FLOATS, RGB_FLOATS, RGBA_HALVES, RGBA_HALVES_OES, RGB_HALVES, RGB_HALVES_OES, RGB_PACKED)

    /** [stored]: the attachment's internal format; a float target stored as RGBA8 reads bytes, [pack] widens them. */
    fun of(format: PixelFormat, stored: Int): Read =
        if (isFloat(format) && stored == Gl.RGBA8) RGBA_BYTES else of(format)

    fun of(format: PixelFormat): Read = when (format) {
        PixelFormat.RGBA8, PixelFormat.SRGBA8, PixelFormat.COMPRESSED_RGBA, PixelFormat.COMPRESSED_SRGBA -> RGBA_BYTES_DIRECT
        PixelFormat.R8, PixelFormat.RGB8 -> RGBA_BYTES
        PixelFormat.RGB32F, PixelFormat.RGBA16F -> RGBA_FLOATS
        PixelFormat.DEPTH32F -> throw IllegalArgumentException("readPixels reads color attachments")
    }

    /**
     * True when a float read of [stored] has no guaranteed pair: RGBA16F (EXT_color_buffer_half_float) or
     * R11F_G11F_B10F (APPLE_color_buffer_packed_float) without EXT_color_buffer_float.
     */
    fun needsImplementationRead(format: PixelFormat, stored: Int, features: GlesFeatures): Boolean =
        !features.colorBufferFloat && isFloat(format) && (stored == Gl.RGBA16F || stored == Gl.R11F_G11F_B10F)

    /** The read for the driver's IMPLEMENTATION_COLOR_READ_FORMAT and _TYPE of the bound float attachment. */
    fun implementation(format: Int, type: Int): Read =
        IMPLEMENTATION_READS.firstOrNull { it.format == format && it.type == type } ?: FALLBACK

    /** Bytes are copied as read, so floats stay in native order whatever [out]'s order. */
    fun pack(format: PixelFormat, read: ByteBuffer, pixels: Int, out: ByteBuffer, from: Read = of(format)) {
        val base = out.position()
        if (isFloat(format) && from !== RGBA_FLOATS) {
            val channels = if (format == PixelFormat.RGB32F) 3 else 4
            if (from === RGBA_BYTES) widen(read, channels, pixels, out, base) else decode(from, read, channels, pixels, out, base)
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

    private fun isFloat(format: PixelFormat) = format == PixelFormat.RGBA16F || format == PixelFormat.RGB32F

    /** RGBA bytes to native-order floats in 0..1, [channels] per pixel. */
    private fun widen(read: ByteBuffer, channels: Int, pixels: Int, out: ByteBuffer, base: Int) {
        val order = out.order()
        out.order(ByteOrder.nativeOrder())
        for (p in 0 until pixels) for (c in 0 until channels) {
            out.putFloat(base + (p * channels + c) * 4, (read.get(p * 4 + c).toInt() and 0xFF) / 255f)
        }
        out.order(order)
    }

    /** A driver-chosen float read to native-order floats, [channels] per pixel; a read without alpha gives 1. */
    private fun decode(from: Read, read: ByteBuffer, channels: Int, pixels: Int, out: ByteBuffer, base: Int) {
        val order = out.order()
        out.order(ByteOrder.nativeOrder())
        read.order(ByteOrder.nativeOrder())
        for (p in 0 until pixels) for (c in 0 until channels) {
            val value = when {
                c >= from.channels -> 1f
                from.element == Element.FLOAT -> read.getFloat((p * from.channels + c) * 4)
                from.element == Element.HALF -> halfToFloat(read.getShort((p * from.channels + c) * 2).toInt() and 0xFFFF)
                else -> packedChannel(read.getInt(p * 4), c)
            }
            out.putFloat(base + (p * channels + c) * 4, value)
        }
        out.order(order)
    }

    private fun copy(read: ByteBuffer, stride: Int, keep: Int, pixels: Int, out: ByteBuffer, base: Int) {
        for (p in 0 until pixels) for (b in 0 until keep) out.put(base + p * keep + b, read.get(p * stride + b))
    }

    /** IEEE 754 binary16 bits to a float. */
    fun halfToFloat(bits: Int): Float {
        val magnitude = unsignedSmallFloat(bits and 0x7FFF, MANTISSA_HALF)
        return if (bits and 0x8000 != 0) -magnitude else magnitude
    }

    /** Channel [channel] of an UNSIGNED_INT_10F_11F_11F_REV texel: red and green are 11-bit floats, blue 10-bit. */
    fun packedChannel(texel: Int, channel: Int): Float = when (channel) {
        0 -> unsignedSmallFloat(texel and 0x7FF, MANTISSA_11)
        1 -> unsignedSmallFloat((texel ushr 11) and 0x7FF, MANTISSA_11)
        else -> unsignedSmallFloat((texel ushr 22) and 0x3FF, MANTISSA_10)
    }

    /** A 5-bit exponent (bias 15) above [mantissaBits] bits of mantissa, the layout of halves and packed floats. */
    private fun unsignedSmallFloat(bits: Int, mantissaBits: Int): Float {
        val exponent = bits ushr mantissaBits
        val mantissa = bits and ((1 shl mantissaBits) - 1)
        val scale = (1 shl mantissaBits).toFloat()
        return when (exponent) {
            0 -> mantissa / scale * SUBNORMAL
            0x1F -> if (mantissa == 0) Float.POSITIVE_INFINITY else Float.NaN
            else -> Math.scalb(1f + mantissa / scale, exponent - 15)
        }
    }

    private const val MANTISSA_HALF = 10
    private const val MANTISSA_11 = 6
    private const val MANTISSA_10 = 5
    private const val SUBNORMAL = 1f / 16384f
}
