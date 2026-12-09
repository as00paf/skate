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
        val image = images().decodeFile(filePath, flipOnLoad) ?: throw IllegalStateException("Could not decode texture $filePath")
        return TextureData(image.width, image.height, image.pixels, flipOnLoad, filePath, TextureImportSettings.forPath(filePath))
    }

    /** Thread-safe: decodes an encoded image (PNG, JPEG, ...) held in [buffer]; touches no GL state. */
    fun decodeFromMemory(buffer: ByteBuffer, flipOnLoad: Boolean = false, filePath: String? = null): TextureData {
        val image = images().decode(buffer, flipOnLoad)
            ?: throw IllegalStateException("Could not decode texture data: ${images().failureReason()}")
        return TextureData(image.width, image.height, image.pixels, flipOnLoad, filePath)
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