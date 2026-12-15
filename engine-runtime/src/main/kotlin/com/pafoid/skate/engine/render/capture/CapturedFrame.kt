package com.pafoid.skate.engine.render.capture

/** A rendered frame: RGBA8, [width] x [height], top row first (the order PNG writers expect). */
class CapturedFrame(val width: Int, val height: Int, val rgba: ByteArray) {
    init {
        require(width > 0 && height > 0) { "empty frame $width x $height" }
        require(rgba.size == width * height * BYTES_PER_PIXEL) { "${rgba.size} bytes for a $width x $height RGBA frame" }
    }

    /** Packed 0xRRGGBBAA of the pixel at column [x], row [y] from the top. */
    fun pixel(x: Int, y: Int): Int {
        val i = (y * width + x) * BYTES_PER_PIXEL
        return ((rgba[i].toInt() and 0xFF) shl 24) or ((rgba[i + 1].toInt() and 0xFF) shl 16) or
            ((rgba[i + 2].toInt() and 0xFF) shl 8) or (rgba[i + 3].toInt() and 0xFF)
    }

    companion object {
        const val BYTES_PER_PIXEL = 4

        /** From a GPU readback, whose rows start at the bottom. */
        fun fromBottomUp(width: Int, height: Int, rows: ByteArray): CapturedFrame {
            val stride = width * BYTES_PER_PIXEL
            require(rows.size == stride * height) { "${rows.size} bytes for a $width x $height RGBA frame" }
            val flipped = ByteArray(rows.size)
            for (row in 0 until height) System.arraycopy(rows, row * stride, flipped, (height - 1 - row) * stride, stride)
            return CapturedFrame(width, height, flipped)
        }
    }
}
