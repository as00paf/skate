package com.pafoid.skate.engine.assets.cooked

import com.pafoid.skate.engine.assets.decode.ImageDecoder
import com.pafoid.skate.engine.assets.decode.PlatformDecoders
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.platform.memory.NativeMemory
import java.io.File
import java.nio.ByteBuffer

/**
 * Cooks images to `<file>.ktx2` (ASTC 4x4) and `<file>.etc2.ktx2` (ETC2, for GL ES 3.0 GPUs without ASTC), with mips.
 * [decode] is the desktop fallback for both.
 */
object TextureCooker {
    const val EXTENSION = "ktx2"

    /** Bump when a code change alters what [cook] writes for the same image and settings (as a schema bump). */
    const val VERSION = 1

    enum class Format(val suffix: String) {
        ASTC(".$EXTENSION"),
        ETC2(".etc2.$EXTENSION"),
    }

    /** LDR images; `.hdr` and other float formats stay as they are. */
    val SOURCE_EXTENSIONS = setOf("png", "jpg", "jpeg", "tga", "bmp", "gif", "psd", "webp")

    fun isCookable(path: String): Boolean = path.substringAfterLast('.', "").lowercase() in SOURCE_EXTENSIONS

    fun cookedPath(path: String): String = cookedPath(path, Format.ASTC)

    fun cookedPath(path: String, format: Format): String = path + format.suffix

    /** Every cooked file of [path], in the desktop fallback's order of preference. */
    fun cookedPaths(path: String): List<String> = Format.entries.map { cookedPath(path, it) }

    /** Every GL ES 3.0 GPU reads ETC2. */
    fun pick(supportsAstc: Boolean): Format = if (supportsAstc) Format.ASTC else Format.ETC2

    fun cookedPathFor(path: String, supportsAstc: Boolean): String = cookedPath(path, pick(supportsAstc))

    fun cook(file: File, settings: TextureImportSettings = TextureImportSettings.read(file), images: ImageDecoder = PlatformDecoders.image): ByteArray? =
        cookAll(file, settings, images, setOf(Format.ASTC))?.get(Format.ASTC)

    fun cookAll(
        file: File,
        settings: TextureImportSettings = TextureImportSettings.read(file),
        images: ImageDecoder = PlatformDecoders.image,
        formats: Set<Format> = Format.entries.toSet(),
    ): Map<Format, ByteArray>? {
        val image = images.decodeFile(file.path, flip = false, channels = 4) ?: return null
        val rgba = try {
            ByteArray(image.width * image.height * 4).also { image.pixels.duplicate().get(it) }
        } finally {
            images.free(image.pixels)
        }
        return cookAll(rgba, image.width, image.height, settings, formats)
    }

    fun cook(rgba: ByteArray, width: Int, height: Int, settings: TextureImportSettings, format: Format = Format.ASTC): ByteArray =
        cookAll(rgba, width, height, settings, setOf(format)).getValue(format)

    /** ETC2 is RGBA8 when any texel is not opaque, RGB8 otherwise. */
    fun cookAll(rgba: ByteArray, width: Int, height: Int, settings: TextureImportSettings, formats: Set<Format> = Format.entries.toSet()): Map<Format, ByteArray> {
        val alpha = Etc2.hasAlpha(rgba, width, height)
        val levels = formats.associateWith { ArrayList<ByteArray>() }
        var level = rgba
        var w = width
        var h = height
        val count = settings.mipLevels(width, height)
        repeat(count) { i ->
            levels[Format.ASTC]?.add(Astc.encode(level, w, h))
            levels[Format.ETC2]?.add(Etc2.encode(level, w, h, alpha))
            if (i < count - 1) {
                level = halve(level, w, h)
                w = maxOf(1, w / 2)
                h = maxOf(1, h / 2)
            }
        }
        return levels.mapValues { (format, encoded) -> Ktx2.encode(Ktx2.Image(vkFormat(format, settings.srgb, alpha), width, height, encoded)) }
    }

    private fun vkFormat(format: Format, srgb: Boolean, alpha: Boolean): Int = when (format) {
        Format.ASTC -> if (srgb) Ktx2.ASTC_4x4_SRGB else Ktx2.ASTC_4x4_UNORM
        Format.ETC2 -> when {
            alpha -> if (srgb) Ktx2.ETC2_RGBA8_SRGB else Ktx2.ETC2_RGBA8_UNORM
            else -> if (srgb) Ktx2.ETC2_RGB8_SRGB else Ktx2.ETC2_RGB8_UNORM
        }
    }

    class Decoded(val width: Int, val height: Int, val rgba: ByteArray, val srgb: Boolean, val levels: Int)

    fun decode(ktx2: ByteArray, flip: Boolean = false): Decoded {
        val image = Ktx2.decode(ktx2)
        val rgba = if (Ktx2.isAstc(image.vkFormat)) {
            Astc.decode(image.levels[0], image.width, image.height)
        } else {
            Etc2.decode(image.levels[0], image.width, image.height, Ktx2.hasEtc2Alpha(image.vkFormat))
        }
        return Decoded(image.width, image.height, if (flip) flipRows(rgba, image.width, image.height) else rgba, image.srgb, image.levels.size)
    }

    fun decodeToNative(ktx2: ByteArray, flip: Boolean = false): Pair<Decoded, ByteBuffer> {
        val decoded = decode(ktx2, flip)
        return decoded to NativeMemory.alloc(decoded.rgba.size).put(decoded.rgba).flip()
    }

    /** A 2x2 box filter, edges clamped. */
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
