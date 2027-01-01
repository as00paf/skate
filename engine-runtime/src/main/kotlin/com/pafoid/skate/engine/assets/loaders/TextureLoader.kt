package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.assets.cooked.Ktx2
import com.pafoid.skate.engine.assets.cooked.TextureCooker
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.decode.ImageDecoder
import com.pafoid.skate.engine.assets.decode.PlatformDecoders
import com.pafoid.skate.engine.assets.meta.TextureCompression
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.platform.memory.NativeMemory
import com.pafoid.skate.engine.render.rhi.BlockFormat
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.texture.TextureQualitySettings
import java.io.File
import java.nio.ByteBuffer

/**
 * Owned by the [ImageDecoder]; hand to [TextureLoader.upload] or [TextureLoader.discard]. [settings] are read with the pixels so the upload needs no file access.
 * With [blocks] (a cooked image the device takes as it is) [pixels] is empty and the levels are uploaded instead.
 */
class TextureData(
    val width: Int,
    val height: Int,
    val pixels: ByteBuffer,
    val flip: Boolean,
    val filePath: String?,
    val settings: TextureImportSettings = TextureImportSettings(),
    val blocks: Ktx2.Image? = null,
)

class TextureLoader(
    private val images: () -> ImageDecoder = { PlatformDecoders.image },
    private val ownDevice: (() -> RhiDevice)? = null,
) {
    private fun device(): RhiDevice = ownDevice?.invoke() ?: RhiContext.require()

    /**
     * Thread-safe: touches no GL state. [forUpload]: the data goes to [upload] only, so on a device with
     * [com.pafoid.skate.engine.render.rhi.RhiCaps.blockFormats] the cooked levels are kept as they are; CPU readers of
     * [TextureData.pixels] leave it false and always get RGBA8.
     */
    fun decodeFromFile(filePath: String, flipOnLoad: Boolean = false, forUpload: Boolean = false): TextureData {
        if (forUpload && !flipOnLoad) cookedBlocks(filePath)?.let { return it }
        cookedFile(filePath)?.let { return decodeCooked(it.readBytes(), flipOnLoad, filePath, TextureImportSettings.forPath(filePath)) }
        val image = images().decodeFile(filePath, flipOnLoad) ?: throw IllegalStateException("Could not decode texture $filePath")
        return TextureData(image.width, image.height, image.pixels, flipOnLoad, filePath, TextureImportSettings.forPath(filePath))
    }

    /** Thread-safe: touches no GL state. [forUpload] as in [decodeFromFile]. */
    fun decodeFromMemory(buffer: ByteBuffer, flipOnLoad: Boolean = false, filePath: String? = null, forUpload: Boolean = false): TextureData {
        if (isKtx2(buffer)) {
            val bytes = ByteArray(buffer.remaining()).also { buffer.duplicate().get(it) }
            if (forUpload && !flipOnLoad) blocksData(Ktx2.decode(bytes), filePath, null)?.let { return it }
            return decodeCooked(bytes, flipOnLoad, filePath, null)
        }
        val image = images().decode(buffer, flipOnLoad)
            ?: throw IllegalStateException("Could not decode texture data: ${images().failureReason()}")
        return TextureData(image.width, image.height, image.pixels, flipOnLoad, filePath)
    }

    /** The `.ktx2` itself, or the image's cooked companion when the image is missing. A present image wins: full quality. */
    private fun cookedFile(filePath: String): File? {
        val file = File(filePath)
        if (file.extension.equals(TextureCooker.EXTENSION, ignoreCase = true)) return file
        if (file.isFile || !TextureCooker.isCookable(filePath)) return null
        return TextureCooker.cookedPaths(filePath).map(::File).firstOrNull { it.isFile }
    }

    /** What [RhiTexture.uploadBlocks][com.pafoid.skate.engine.render.rhi.RhiTexture.uploadBlocks] takes; empty on desktop or with no device yet. */
    fun blockFormats(): Set<BlockFormat> = (if (ownDevice == null) RhiContext.caps else ownDevice.invoke().caps)?.blockFormats.orEmpty()

    /**
     * On a device with block formats the cooked file wins over the image (no decode, a fraction of the memory): the
     * `.ktx2` itself, or the image's cooked companion in the device's preferred format, then the other one.
     */
    private fun cookedBlocks(filePath: String): TextureData? {
        val formats = blockFormats()
        if (formats.isEmpty()) return null
        val file = File(filePath)
        val candidates = when {
            file.extension.equals(TextureCooker.EXTENSION, ignoreCase = true) -> listOf(file)
            TextureCooker.isCookable(filePath) -> {
                val preferred = TextureCooker.cookedPathFor(filePath, BlockFormat.ASTC_4X4 in formats)
                (listOf(preferred) + TextureCooker.cookedPaths(filePath)).distinct().map(::File)
            }
            else -> return null
        }
        val cooked = candidates.firstOrNull { it.isFile } ?: return null
        return blocksData(Ktx2.decode(cooked.readBytes()), filePath, TextureImportSettings.forPath(filePath), formats)
    }

    /** Null when the device does not take [image]'s format: the caller decodes it to RGBA8. */
    private fun blocksData(image: Ktx2.Image, filePath: String?, settings: TextureImportSettings?, formats: Set<BlockFormat> = blockFormats()): TextureData? {
        val block = blockFormat(image.vkFormat)
        if (block !in formats) return null
        val used = (settings ?: TextureImportSettings()).copy(srgb = image.srgb, mipmaps = image.levels.size > 1)
        return TextureData(image.width, image.height, EMPTY, false, filePath, used, image)
    }

    /** Desktop GPUs lack ASTC and ETC2: level 0 is decoded to RGBA8 and mips are generated on upload. */
    private fun decodeCooked(bytes: ByteArray, flip: Boolean, filePath: String?, settings: TextureImportSettings?): TextureData {
        val (decoded, pixels) = TextureCooker.decodeToNative(bytes, flip)
        val used = settings ?: TextureImportSettings(srgb = decoded.srgb, mipmaps = decoded.levels > 1)
        return TextureData(decoded.width, decoded.height, pixels, flip, filePath, used)
    }

    private fun isKtx2(buffer: ByteBuffer): Boolean {
        if (buffer.remaining() < 12) return false
        val head = ByteArray(12).also { buffer.duplicate().get(it) }
        return Ktx2.isKtx2(head)
    }

    /** GL thread. Frees the decoded pixels. */
    fun upload(data: TextureData): Texture {
        val texture = Texture(data.width, data.height, 1, 4, data.flip, data.filePath)
        uploadToGPU(texture, data)
        return texture
    }

    /** [upload] in steps: a slice of the image, its mips or one cooked level each. */
    suspend fun SequenceScope<Unit>.uploadInSteps(data: TextureData): Texture {
        val desc = desc(data.width, data.height, data.settings)
        val rows = SLICE_BYTES / (data.width * RGBA_BYTES)
        val blocks = data.blocks
        if (blocks == null && (desc.format.isCompressed || rows >= data.height)) return upload(data)
        val made = if (blocks == null) desc else blockDesc(blocks, data.settings)
        val rhi = TextureQualitySettings.createTexture(device(), made)
        try {
            if (blocks == null) uploadSlices(rhi, data.pixels, maxOf(1, rows)) else uploadLevels(rhi, blocks)
        } catch (e: Throwable) {
            TextureQualitySettings.close(rhi)
            throw e
        } finally {
            discard(data)
        }
        return Texture(data.width, data.height, 1, RGBA_BYTES, data.flip, data.filePath).also {
            it.rhi = rhi
            it.texId = rhi.nativeHandle.toInt()
        }
    }

    private suspend fun SequenceScope<Unit>.uploadSlices(rhi: RhiTexture, pixels: ByteBuffer, rows: Int) {
        val rowBytes = rhi.desc.width * RGBA_BYTES
        for (y in 0 until rhi.desc.height step rows) {
            val height = minOf(rows, rhi.desc.height - y)
            val slice = pixels.slice(pixels.position() + y * rowBytes, height * rowBytes)
            rhi.uploadRegion(0, y, rhi.desc.width, height, slice)
            yield(Unit)
        }
        if (rhi.desc.mipLevels > 1) rhi.generateMips()
    }

    private suspend fun SequenceScope<Unit>.uploadLevels(rhi: RhiTexture, image: Ktx2.Image) {
        image.levels.indices.forEach { level ->
            if (level > 0) yield(Unit)
            uploadLevel(rhi, image, level)
        }
    }

    fun discard(data: TextureData) {
        if (data.blocks == null) images().free(data.pixels)
    }

    /** GL thread. Keeps the same object. */
    fun replace(texture: Texture, data: TextureData) {
        delete(texture)
        texture.width = data.width
        texture.height = data.height
        texture.channels = 4
        texture.flip = data.flip
        uploadToGPU(texture, data)
    }

    fun delete(texture: Texture) {
        texture.rhi?.let(TextureQualitySettings::close)
        texture.rhi = null
        texture.texId = -1
    }

    fun loadFromFile(filePath: String, flipOnLoad: Boolean = false): Texture = upload(decodeFromFile(filePath, flipOnLoad, forUpload = true))

    fun loadFromBuffer(buffer: ByteBuffer, flipOnLoad: Boolean = false): Texture = upload(decodeFromMemory(buffer, flipOnLoad, forUpload = true))

    private fun uploadToGPU(texture: Texture, data: TextureData) {
        val blocks = data.blocks
        if (blocks == null) uploadToGPU(texture, data.pixels, data.settings) else uploadBlocks(texture, blocks, data.settings)
    }

    /** GL thread only. Every cooked level as it is; the device builds no mips. */
    private fun uploadBlocks(texture: Texture, image: Ktx2.Image, settings: TextureImportSettings) {
        texture.rhi?.let(TextureQualitySettings::close)
        val rhi = TextureQualitySettings.createTexture(device(), blockDesc(image, settings))
        try {
            image.levels.indices.forEach { uploadLevel(rhi, image, it) }
        } catch (e: Throwable) {
            TextureQualitySettings.close(rhi)
            throw e
        }
        texture.rhi = rhi
        texture.texId = rhi.nativeHandle.toInt()
    }

    private fun uploadLevel(rhi: RhiTexture, image: Ktx2.Image, level: Int) {
        val bytes = image.levels[level]
        val buffer = NativeMemory.alloc(bytes.size).put(bytes).flip()
        try {
            rhi.uploadBlocks(level, buffer)
        } finally {
            NativeMemory.free(buffer)
        }
    }

    private fun uploadToGPU(texture: Texture, pixels: ByteBuffer, settings: TextureImportSettings) { // GL thread only
        try {
            texture.rhi?.let(TextureQualitySettings::close)
            val rhi = TextureQualitySettings.createTexture(device(), desc(texture.width, texture.height, settings))
            rhi.upload(0, 0, pixels)
            if (rhi.desc.mipLevels > 1) rhi.generateMips()
            texture.rhi = rhi
            texture.texId = rhi.nativeHandle.toInt()
        } finally {
            images().free(pixels)
        }
    }

    companion object {
        private const val RGBA_BYTES = 4

        /** Copied to the driver in about a millisecond on a PC. */
        private const val SLICE_BYTES = 2 shl 20

        private val EMPTY: ByteBuffer = ByteBuffer.allocateDirect(0)

        fun blockFormat(vkFormat: Int): BlockFormat = when {
            Ktx2.isAstc(vkFormat) -> BlockFormat.ASTC_4X4
            Ktx2.hasEtc2Alpha(vkFormat) -> BlockFormat.ETC2_RGBA8
            else -> BlockFormat.ETC2_RGB8
        }

        /** [TextureDesc.format] only says whether the blocks are sRGB. */
        fun blockDesc(image: Ktx2.Image, settings: TextureImportSettings): TextureDesc = TextureDesc(
            TextureType.TEXTURE_2D, if (image.srgb) PixelFormat.SRGBA8 else PixelFormat.RGBA8, image.width, image.height,
            mipLevels = image.levels.size, sampler = settings.copy(mipmaps = image.levels.size > 1).sampler(),
            blocks = blockFormat(image.vkFormat),
        )

        fun format(settings: TextureImportSettings): PixelFormat {
            val compressed = settings.compression == TextureCompression.COMPRESSED
            return when {
            compressed && settings.srgb -> PixelFormat.COMPRESSED_SRGBA
            compressed -> PixelFormat.COMPRESSED_RGBA
            settings.srgb -> PixelFormat.SRGBA8
            else -> PixelFormat.RGBA8
            }
        }

        fun desc(width: Int, height: Int, settings: TextureImportSettings): TextureDesc = TextureDesc(
            TextureType.TEXTURE_2D, format(settings), width, height,
            mipLevels = settings.mipLevels(width, height), sampler = settings.sampler(),
        )
    }
}