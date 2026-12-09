package com.pafoid.skate.engine.assets.cooked

import com.pafoid.skate.engine.assets.decode.ImageDecoder
import com.pafoid.skate.engine.assets.decode.PlatformDecoders
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.platform.memory.NativeMemory
import java.io.File
import java.nio.ByteBuffer

/**
 * Texture cooking (AST-73, TLG-12 §6 slice 8): the export writes each packed image as `<file>.ktx2`, ASTC 4x4 with its
 * mip chain, for GPUs that sample ASTC (GL ES). [decode] is the desktop fallback: level 0 back to RGBA8.
 */
object TextureCooker {
    const val EXTENSION = "ktx2"

    /** LDR images; `.hdr` and other float formats stay as they are. */
    val SOURCE_EXTENSIONS = setOf("png", "jpg", "jpeg", "tga", "bmp", "gif", "psd", "webp")

    fun isCookable(path: String): Boolean = path.substringAfterLast('.', "").lowercase() in SOURCE_EXTENSIONS

    fun cookedPath(path: String): String = "$path.$EXTENSION"

    /** [file] cooked under [settings] (sRGB, mipmaps); null when it cannot be decoded. */
    fun cook(file: File, settings: TextureImportSettings = TextureImportSettings.read(file), images: ImageDecoder = PlatformDecoders.image): ByteArray? {
        val image = images.decodeFile(file.path, flip = false, channels = 4) ?: return null
        val rgba = try {
            ByteArray(image.width * image.height * 4).also { image.pixels.duplicate().get(it) }
        } finally {
            images.free(image.pixels)
        }
        return cook(rgba, image.width, image.height, settings)
    }

    fun cook(rgba: ByteArray, width: Int, height: Int, settings: TextureImportSettings): ByteArray {
        val levels = ArrayList<ByteArray>()
        var level = rgba
        var w = width
        var h = height
        val count = settings.mipLevels(width, height)
        repeat(count) { i ->
            levels += Astc.encode(level, w, h)
            if (i < count - 1) {
                level = halve(level, w, h)
                w = maxOf(1, w / 2)
                h = maxOf(1, h / 2)
            }
        }
        val format = if (settings.srgb) Ktx2.ASTC_4x4_SRGB else Ktx2.ASTC_4x4_UNORM
        return Ktx2.encode(Ktx2.Image(format, width, height, levels))
    }

    /** RGBA8 of a cooked texture's first level; [srgb] and [levels] as cooked. */
    class Decoded(val width: Int, val height: Int, val rgba: ByteArray, val srgb: Boolean, val levels: Int)

    fun decode(ktx2: ByteArray, flip: Boolean = false): Decoded {
        val image = Ktx2.decode(ktx2)
        val rgba = Astc.decode(image.levels[0], image.width, image.height)
        return Decoded(image.width, image.height, if (flip) flipRows(rgba, image.width, image.height) else rgba, image.srgb, image.levels.size)
    }

    /** [decode] into native memory, which `ImageDecoder.free` releases like decoded images. */
    fun decodeToNative(ktx2: ByteArray, flip: Boolean = false): Pair<Decoded, ByteBuffer> {
        val decoded = decode(ktx2, flip)
        return decoded to NativeMemory.alloc(decoded.rgba.size).put(decoded.rgba).flip()
    }

    /** The next mip level: a 2x2 box filter, edges clamped. */
    internal fun halve(rgba: ByteArray, width: Int, height: Int): ByteArray {
        val w = maxOf(1, width / 2)
        val h = maxOf(1, height / 2)
        val out = ByteArray(w * h * 4)
        for (y in 0 until h) for (x in 0 until w) {
            val x0 = minOf(x * 2, width - 1); val x1 = minOf(x * 2 + 1, width - 1)
            val y0 = minOf(y * 2, height - 1); val y1 = minOf(y * 2 + 1, height - 1)
            for (c in 0 until 4) {
                val sum = at(rgba, width, x0, y0, c) + at(rgba, width, x1, y0, c) + at(rgba, width, x0, y1, c) + at(rgba, width, x1, y1, c)
                out[(y * w + x) * 4 + c] = ((sum + 2) / 4).toByte()
            }
        }
        return out
    }

    private fun at(rgba: ByteArray, width: Int, x: Int, y: Int, c: Int) = rgba[(y * width + x) * 4 + c].toInt() and 0xFF

    private fun flipRows(rgba: ByteArray, width: Int, height: Int): ByteArray {
        val row = width * 4
        val out = ByteArray(rgba.size)
        for (y in 0 until height) System.arraycopy(rgba, y * row, out, (height - 1 - y) * row, row)
        return out
    }
}
