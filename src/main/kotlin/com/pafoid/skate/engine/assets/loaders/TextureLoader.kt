package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.assets.meta.TextureCompression
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.decode.ImageDecoder
import com.pafoid.skate.engine.assets.decode.PlatformDecoders
import com.pafoid.skate.engine.assets.cooked.Ktx2
import com.pafoid.skate.engine.assets.cooked.TextureCooker
import java.io.File
import java.nio.ByteBuffer

/**
 * CPU-side decoded pixels (owned by the [ImageDecoder]); hand to [TextureLoader.upload] or [TextureLoader.discard]. [settings] are the
 * file's import settings (AST-45), read with the pixels so the upload needs no file access.
 */
class TextureData(
    val width: Int,
    val height: Int,
    val pixels: ByteBuffer,
    val flip: Boolean,
    val filePath: String?,
    val settings: TextureImportSettings = TextureImportSettings(),
)

class TextureLoader(
    private val images: () -> ImageDecoder = { PlatformDecoders.image },
    private val device: () -> RhiDevice = RhiContext::require,
) {

    /** Thread-safe: touches no GL state. Reads the file's import settings from its `.meta` sidecar (AST-45). */
    fun decodeFromFile(filePath: String, flipOnLoad: Boolean = false): TextureData {
        cookedFile(filePath)?.let { return decodeCooked(it.readBytes(), flipOnLoad, filePath, TextureImportSettings.forPath(filePath)) }
        val image = images().decodeFile(filePath, flipOnLoad) ?: throw IllegalStateException("Could not decode texture $filePath")
        return TextureData(image.width, image.height, image.pixels, flipOnLoad, filePath, TextureImportSettings.forPath(filePath))
    }

    /** Thread-safe: decodes an encoded image (PNG, JPEG, ...) held in [buffer]; touches no GL state. */
    fun decodeFromMemory(buffer: ByteBuffer, flipOnLoad: Boolean = false, filePath: String? = null): TextureData {
        if (isKtx2(buffer)) {
            val bytes = ByteArray(buffer.remaining()).also { buffer.duplicate().get(it) }
            return decodeCooked(bytes, flipOnLoad, filePath, null)
        }
        val image = images().decode(buffer, flipOnLoad)
            ?: throw IllegalStateException("Could not decode texture data: ${images().failureReason()}")
        return TextureData(image.width, image.height, image.pixels, flipOnLoad, filePath)
    }

    /**
     * AST-73: the cooked `.ktx2` to read for [filePath]: the file itself, or its companion (ASTC, else ETC2, AST-76) when
     * the image is missing (a pack that carries only cooked textures). A present image wins: the desktop keeps full quality.
     */
    private fun cookedFile(filePath: String): File? {
        val file = File(filePath)
        if (file.extension.equals(TextureCooker.EXTENSION, ignoreCase = true)) return file
        if (file.isFile || !TextureCooker.isCookable(filePath)) return null
        return TextureCooker.cookedPaths(filePath).map(::File).firstOrNull { it.isFile }
    }

    /** The desktop fallback for ASTC and ETC2, which its GPUs lack: level 0 decoded to RGBA8 (mips are generated on upload). */
    private fun decodeCooked(bytes: ByteArray, flip: Boolean, filePath: String?, settings: TextureImportSettings?): TextureData {
        val (decoded, pixels) = TextureCooker.decodeToNative(bytes, flip)
        // In memory there is no sidecar: the cooked file says whether it is sRGB and has mips.
        val used = settings ?: TextureImportSettings(srgb = decoded.srgb, mipmaps = decoded.levels > 1)
        return TextureData(decoded.width, decoded.height, pixels, flip, filePath, used)
    }

    private fun isKtx2(buffer: ByteBuffer): Boolean {
        if (buffer.remaining() < 12) return false
        val head = ByteArray(12).also { buffer.duplicate().get(it) }
        return Ktx2.isKtx2(head)
    }

    /** Must be called on the GL thread. Frees the decoded pixels. */
    fun upload(data: TextureData): Texture {
        val texture = Texture(data.width, data.height, 1, 4, data.flip, data.filePath)
        uploadToGPU(texture, data.pixels, data.settings)
        return texture
    }

    fun discard(data: TextureData) = images().free(data.pixels)

    /** Hot reload: swaps the GPU payload of [texture] for [data] while keeping the same object. GL thread only. */
    fun replace(texture: Texture, data: TextureData) {
        delete(texture)
        texture.width = data.width
        texture.height = data.height
        texture.channels = 4
        texture.flip = data.flip
        uploadToGPU(texture, data.pixels, data.settings)
    }

    fun delete(texture: Texture) {
        texture.rhi?.close()
        texture.rhi = null
        texture.texId = -1
    }

    fun loadFromFile(filePath: String, flipOnLoad: Boolean = false): Texture = upload(decodeFromFile(filePath, flipOnLoad))

    fun loadFromBuffer(buffer: ByteBuffer, flipOnLoad: Boolean = false): Texture = upload(decodeFromMemory(buffer, flipOnLoad))

    private fun uploadToGPU(texture: Texture, pixels: ByteBuffer, settings: TextureImportSettings) { // GL thread only
        try {
            texture.rhi?.close()
            val rhi = device().createTexture(desc(texture.width, texture.height, settings))
            rhi.upload(0, 0, pixels)
            if (rhi.desc.mipLevels > 1) rhi.generateMips()
            texture.rhi = rhi
            texture.texId = rhi.nativeHandle.toInt()
        } finally {
            images().free(pixels)
        }
    }

    companion object {
        fun format(settings: TextureImportSettings): PixelFormat {
            val compressed = settings.compression == TextureCompression.COMPRESSED
            return when {
            compressed && settings.srgb -> PixelFormat.COMPRESSED_SRGBA
            compressed -> PixelFormat.COMPRESSED_RGBA
            settings.srgb -> PixelFormat.SRGBA8
            else -> PixelFormat.RGBA8
            }
        }

        /**
         * The GPU texture of a [width] x [height] image with [settings]: format (sRGB, compressed), filtering, wrap
         * and mip levels.
         */
        fun desc(width: Int, height: Int, settings: TextureImportSettings): TextureDesc = TextureDesc(
            TextureType.TEXTURE_2D, format(settings), width, height,
            mipLevels = settings.mipLevels(width, height), sampler = settings.sampler(),
        )
    }
}