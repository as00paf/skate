package com.pafoid.skate.engine.assets.decode.desktop

import com.pafoid.skate.engine.assets.decode.DecodedImage
import com.pafoid.skate.engine.assets.decode.ImageDecoder
import com.pafoid.skate.engine.assets.loaders.WebpDecoder
import com.pafoid.skate.engine.platform.memory.DirectBufferAllocator
import org.lwjgl.stb.STBImage.stbi_failure_reason
import org.lwjgl.stb.STBImage.stbi_image_free
import org.lwjgl.stb.STBImage.stbi_load
import org.lwjgl.stb.STBImage.stbi_load_from_memory
import org.lwjgl.stb.STBImage.stbi_set_flip_vertically_on_load_thread
import java.io.File
import java.nio.ByteBuffer
import java.nio.IntBuffer

/** Desktop [ImageDecoder]: STB, then ImageIO for WebP (which STB cannot read; RGBA only). */
class StbImageDecoder : ImageDecoder {
    override fun decode(encoded: ByteBuffer, flip: Boolean, channels: Int): DecodedImage? =
        stb(flip, channels) { w, h, c -> stbi_load_from_memory(encoded, w, h, c, channels) }
            ?: webp(channels) { WebpDecoder.decode(encoded, flip) }

    override fun decodeFile(path: String, flip: Boolean, channels: Int): DecodedImage? =
        stb(flip, channels) { w, h, c -> stbi_load(path, w, h, c, channels) }
            ?: webp(channels) { WebpDecoder.decodeFile(File(path), flip) }

    override fun failureReason(): String? = stbi_failure_reason()

    override fun free(pixels: ByteBuffer) = stbi_image_free(pixels)

    private inline fun stb(flip: Boolean, channels: Int, load: (IntBuffer, IntBuffer, IntBuffer) -> ByteBuffer?): DecodedImage? {
        val w = intOut(); val h = intOut(); val c = intOut()
        stbi_set_flip_vertically_on_load_thread(if (flip) 1 else 0)
        val pixels = load(w, h, c) ?: return null
        return DecodedImage(w.get(0), h.get(0), if (channels == 0) c.get(0) else channels, pixels)
    }

    private inline fun webp(channels: Int, decode: () -> WebpDecoder.Decoded?): DecodedImage? {
        if (channels != 0 && channels != 4) return null
        val image = decode() ?: return null
        return DecodedImage(image.width, image.height, 4, image.pixels)
    }

    private fun intOut(): IntBuffer = DirectBufferAllocator.alloc(Int.SIZE_BYTES).asIntBuffer()
}
