package com.pafoid.skate.engine.assets.decode

import java.nio.ByteBuffer

/** Decoded pixels: [channels] bytes per texel, row by row. Give them back with [ImageDecoder.free]. */
class DecodedImage(val width: Int, val height: Int, val channels: Int, val pixels: ByteBuffer)

/**
 * Image decoding at run time (TLG-12 §6 slice 4): STB with an ImageIO WebP fallback on the desktop, the platform's
 * codecs elsewhere. Thread-safe.
 */
interface ImageDecoder {
    /**
     * [encoded] (PNG, JPEG, TGA, BMP, WebP, ...) as [channels] bytes per texel (0: the image's own count), the
     * bottom row first when [flip]; null when it cannot be decoded. [encoded]'s position is left unchanged.
     */
    fun decode(encoded: ByteBuffer, flip: Boolean = false, channels: Int = 4): DecodedImage?

    /** The image file at [path], as [decode]; null when it is missing or cannot be decoded. */
    fun decodeFile(path: String, flip: Boolean = false, channels: Int = 4): DecodedImage?

    /** Why the last failed decode on this thread failed, when the decoder knows. */
    fun failureReason(): String?

    /** Releases pixels this decoder returned. */
    fun free(pixels: ByteBuffer)
}
