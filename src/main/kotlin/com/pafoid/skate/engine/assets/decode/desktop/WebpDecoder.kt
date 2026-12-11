package com.pafoid.skate.engine.assets.decode.desktop

import com.pafoid.skate.engine.platform.memory.NativeMemory
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import javax.imageio.ImageIO

/** WebP fallback for stb, which cannot decode it (AST-54). Pure Java (TwelveMonkeys ImageIO plugin); no GL state. */
object WebpDecoder {
    /** RGBA8 pixels in `NativeMemory`; free with `stbi_image_free` like stb's own buffers. */
    class Decoded(val width: Int, val height: Int, val pixels: ByteBuffer)

    fun isWebp(b: ByteArray): Boolean = b.size >= 12 &&
        b[0] == 'R'.code.toByte() && b[1] == 'I'.code.toByte() && b[2] == 'F'.code.toByte() && b[3] == 'F'.code.toByte() &&
        b[8] == 'W'.code.toByte() && b[9] == 'E'.code.toByte() && b[10] == 'B'.code.toByte() && b[11] == 'P'.code.toByte()

    fun decode(buffer: ByteBuffer, flip: Boolean): Decoded? {
        val bytes = ByteArray(buffer.remaining()).also { buffer.duplicate().get(it) }
        return decode(bytes, flip)
    }

    fun decodeFile(file: java.io.File, flip: Boolean): Decoded? =
        runCatching { file.readBytes() }.getOrNull()?.let { decode(it, flip) }

    /** Null when [bytes] is not a decodable WebP. */
    fun decode(bytes: ByteArray, flip: Boolean): Decoded? {
        if (!isWebp(bytes)) return null
        val image = runCatching { ImageIO.read(ByteArrayInputStream(bytes)) }.getOrNull() ?: return null
        val w = image.width
        val h = image.height
        val argb = IntArray(w * h)
        image.getRGB(0, 0, w, h, argb, 0, w)
        val out = NativeMemory.alloc(w * h * 4)
        for (y in 0 until h) {
            val row = if (flip) h - 1 - y else y
            for (x in 0 until w) {
                val p = argb[row * w + x]
                out.put((p shr 16).toByte()).put((p shr 8).toByte()).put(p.toByte()).put((p ushr 24).toByte())
            }
        }
        out.flip()
        return Decoded(w, h, out)
    }
}
