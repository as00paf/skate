package com.pafoid.skate.engine.assets.decode

import java.nio.ByteBuffer

/** Give the pixels back with [ImageDecoder.free]. */
class DecodedImage(val width: Int, val height: Int, val channels: Int, val pixels: ByteBuffer)

/** Thread-safe. */
interface ImageDecoder {
    /** [channels] 0 keeps the image's own count. [encoded]'s position is left unchanged. */
    fun decode(encoded: ByteBuffer, flip: Boolean = false, channels: Int = 4): DecodedImage?

    fun decodeFile(path: String, flip: Boolean = false, channels: Int = 4): DecodedImage?

    /** Per thread. */
    fun failureReason(): String?

    fun free(pixels: ByteBuffer)
}
