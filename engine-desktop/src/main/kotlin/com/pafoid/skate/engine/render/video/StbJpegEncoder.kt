package com.pafoid.skate.engine.render.video

import org.lwjgl.stb.STBIWriteCallback
import org.lwjgl.stb.STBImageWrite.stbi_write_jpg_to_func
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer

/** JPEG through stb_image_write. */
class StbJpegEncoder : JpegEncoder {
    override fun encode(rgba: ByteBuffer, width: Int, height: Int, quality: Int): ByteArray {
        val out = ByteArrayOutputStream(width * height / 2)
        val written = STBIWriteCallback.create { _, data, size ->
            val bytes = ByteArray(size)
            STBIWriteCallback.getData(data, size).get(bytes)
            out.write(bytes, 0, size)
        }.use { stbi_write_jpg_to_func(it, 0L, width, height, 4, rgba, quality) }
        if (written == 0) throw IOException("could not encode a $width x $height frame as JPEG")
        return out.toByteArray()
    }
}
