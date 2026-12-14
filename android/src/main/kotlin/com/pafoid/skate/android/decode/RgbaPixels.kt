package com.pafoid.skate.android.decode

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** RGBA8 rows (top first) to the channel count the engine asks for, as STB converts them. */
object RgbaPixels {
    /**
     * [rgba] (read from 0, left unchanged) to a new buffer: 1 channel is grey, 2 grey and alpha, 3 RGB. Grey is STB's
     * weighting: (77 R + 150 G + 29 B) / 256. [flip] puts the bottom row first.
     */
    fun convert(rgba: ByteBuffer, width: Int, height: Int, channels: Int, flip: Boolean): ByteBuffer {
        require(channels in 1..3) { "channels must be 1 to 3: $channels" }
        require(rgba.capacity() >= width * height * 4) { "${rgba.capacity()} bytes for ${width}x$height RGBA" }
        val out = ByteBuffer.allocateDirect(width * height * channels).order(ByteOrder.nativeOrder())
        for (row in 0 until height) {
            var i = (if (flip) height - 1 - row else row) * width * 4
            repeat(width) {
                val r = rgba.get(i).toInt() and 0xFF
                val g = rgba.get(i + 1).toInt() and 0xFF
                val b = rgba.get(i + 2).toInt() and 0xFF
                when (channels) {
                    1 -> out.put(grey(r, g, b))
                    2 -> out.put(grey(r, g, b)).put(rgba.get(i + 3))
                    else -> out.put(r.toByte()).put(g.toByte()).put(b.toByte())
                }
                i += 4
            }
        }
        return out.flip() as ByteBuffer
    }

    /** Swaps [rows] rows of [rowBytes] each in place, so the bottom row comes first. */
    fun flipRows(pixels: ByteBuffer, rowBytes: Int, rows: Int) {
        val top = ByteArray(rowBytes)
        val bottom = ByteArray(rowBytes)
        for (row in 0 until rows / 2) {
            val a = row * rowBytes
            val b = (rows - 1 - row) * rowBytes
            pixels.position(a); pixels.get(top)
            pixels.position(b); pixels.get(bottom)
            pixels.position(a); pixels.put(bottom)
            pixels.position(b); pixels.put(top)
        }
        pixels.position(0)
    }

    private fun grey(r: Int, g: Int, b: Int): Byte = ((r * 77 + g * 150 + b * 29) shr 8).toByte()
}
