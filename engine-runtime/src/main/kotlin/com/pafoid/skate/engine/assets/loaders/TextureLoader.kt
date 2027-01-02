package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.assets.cooked.Ktx2
import com.pafoid.skate.engine.assets.cooked.TextureCooker
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.decode.DecodedImage
import com.pafoid.skate.engine.assets.decode.ImageDecoder
import com.pafoid.skate.engine.assets.decode.PlatformDecoders
import com.pafoid.skate.engine.assets.meta.TextureCompression
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.platform.memory.NativeMemory
import com.pafoid.skate.engine.render.rhi.BlockCompression
import com.pafoid.skate.engine.render.rhi.BlockFormat
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiCaps
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.texture.TextureQualitySettings
import java.io.File
import java.nio.ByteBuffer

/** Every level of an image, in blocks the device of [desc] stores as they are. */
class TextureBlocks(val desc: TextureDesc, val levels: List<ByteArray>)

/**
 * Owned by the [ImageDecoder]; hand to [TextureLoader.upload] or [TextureLoader.discard]. [settings] are read with the pixels so the upload needs no file access.
 * With [blocks] (cooked, or encoded while decoding for the COMPRESSED setting) [pixels] is empty and the levels are
 * uploaded instead. [upload][TextureLoader.upload] never encodes: pixels are stored uncompressed.
 */
class TextureData(
    image: DecodedImage,
    val flip: Boolean,
    val filePath: String?,
    val settings: TextureImportSettings = TextureImportSettings(),
    val blocks: TextureBlocks? = null,
) {
    val width: Int = image.width
    val height: Int = image.height
    val pixels: ByteBuffer = image.pixels
}

class TextureLoader(
    private val images: () -> ImageDecoder = { PlatformDecoders.image },
    private val ownDevice: (() -> RhiDevice)? = null,
) {
    private fun device(): RhiDevice = ownDevice?.invoke() ?: RhiContext.require()

    /**
     * Thread-safe: touches no GL state. [forUpload]: the data goes to [upload] only, so on a device with
     * [RhiCaps.blockFormats] the cooked levels are kept as they are, and on one with [RhiCaps.blockCompression] a
     * COMPRESSED texture is encoded here; CPU readers of [TextureData.pixels] leave it false and always get RGBA8.
     */
    fun decodeFromFile(filePath: String, flipOnLoad: Boolean = false, forUpload: Boolean = false): TextureData {
        if (forUpload && !flipOnLoad) cookedBlocks(filePath)?.let { return it }
        val pixels = decodePixels(filePath, flipOnLoad)
        return if (forUpload) compressed(pixels) else pixels
    }

    private fun decodePixels(filePath: String, flipOnLoad: Boolean): TextureData {
        val settings = TextureImportSettings.forPath(filePath)
        cookedFile(filePath)?.let { return decodeCooked(it.readBytes(), flipOnLoad, filePath, settings) }
        val image = images().decodeFile(filePath, flipOnLoad) ?: throw IllegalStateException("Could not decode texture $filePath")
        return TextureData(image, flipOnLoad, filePath, settings)
    }

    /** [data] in blocks when its settings ask for them and the device stores them; its pixels are then freed. */
    private fun compressed(data: TextureData): TextureData {
        val wanted = data.settings.compression == TextureCompression.COMPRESSED
        if (!wanted || caps()?.blockCompression != true) return data
        val desc = desc(data.width, data.height, data.settings)
        val levels = try {
            val rgba = ByteArray(data.width * data.height * RGBA_BYTES).also { data.pixels.duplicate().get(it) }
            BlockCompression.encodeLevels(rgba, data.width, data.height, desc.mipLevels, data.settings.srgb)
        } finally {
            discard(data)
        }
        val blocks = TextureBlocks(desc, levels)
        return TextureData(noPixels(data.width, data.height), data.flip, data.filePath, data.settings, blocks)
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
        return TextureData(image, flipOnLoad, filePath)
    }

    /** The `.ktx2` itself, or the image's cooked companion when the image is missing. A present image wins: full quality. */
    private fun cookedFile(filePath: String): File? {
        val file = File(filePath)
        if (file.extension.equals(TextureCooker.EXTENSION, ignoreCase = true)) return file
        if (file.isFile || !TextureCooker.isCookable(filePath)) return null
        return TextureCooker.cookedPaths(filePath).map(::File).firstOrNull { it.isFile }
    }

    /** What [RhiTexture.uploadBlocks][com.pafoid.skate.engine.render.rhi.RhiTexture.uploadBlocks] takes; empty on desktop or with no device yet. */
    fun blockFormats(): Set<BlockFormat> = caps()?.blockFormats.orEmpty()

    private fun caps(): RhiCaps? = if (ownDevice == null) RhiContext.caps else ownDevice.invoke().caps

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
        val blocks = TextureBlocks(blockDesc(image, used), image.levels)
        return TextureData(noPixels(image.width, image.height), false, filePath, used, blocks)
    }

    private fun noPixels(width: Int, height: Int) = DecodedImage(width, height, RGBA_BYTES, EMPTY)

    /** Desktop GPUs lack ASTC and ETC2: level 0 is decoded to RGBA8 and mips are generated on upload. */
    private fun decodeCooked(bytes: ByteArray, flip: Boolean, filePath: String?, settings: TextureImportSettings?): TextureData {
        val (decoded, pixels) = TextureCooker.decodeToNative(bytes, flip)
        val used = settings ?: TextureImportSettings(srgb = decoded.srgb, mipmaps = decoded.levels > 1)
        return TextureData(DecodedImage(decoded.width, decoded.height, RGBA_BYTES, pixels), flip, filePath, used)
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

    /** [upload] in steps: a slice of the image, its mips or one level of blocks each. */
    suspend fun SequenceScope<Unit>.uploadInSteps(data: TextureData): Texture {
        val rows = SLICE_BYTES / (data.width * RGBA_BYTES)
        val blocks = data.blocks
        if (blocks == null && rows >= data.height) return upload(data)
        val desc = blocks?.desc ?: pixelDesc(data.width, data.height, data.settings)
        val rhi = TextureQualitySettings.createTexture(device(), desc)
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

    private suspend fun SequenceScope<Unit>.uploadLevels(rhi: RhiTexture, blocks: TextureBlocks) {
        blocks.levels.forEachIndexed { level, bytes ->
            if (level > 0) yield(Unit)
            uploadLevel(rhi, level, bytes)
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
        if (blocks == null) uploadToGPU(texture, data.pixels, data.settings) else uploadBlocks(texture, blocks)
    }

    /** GL thread only. Every level as it is; the device builds no mips. */
    private fun uploadBlocks(texture: Texture, blocks: TextureBlocks) {
        texture.rhi?.let(TextureQualitySettings::close)
        val rhi = TextureQualitySettings.createTexture(device(), blocks.desc)
        try {
            blocks.levels.forEachIndexed { level, bytes -> uploadLevel(rhi, level, bytes) }
        } catch (e: Throwable) {
            TextureQualitySettings.close(rhi)
            throw e
        }
        texture.rhi = rhi
        texture.texId = rhi.nativeHandle.toInt()
    }

    private fun uploadLevel(rhi: RhiTexture, level: Int, bytes: ByteArray) {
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
            val rhi = TextureQualitySettings.createTexture(device(), pixelDesc(texture.width, texture.height, settings))
            rhi.upload(0, 0, pixels)
            if (rhi.desc.mipLevels > 1) rhi.generateMips()
            texture.rhi = rhi
            texture.texId = rhi.nativeHandle.toInt()
        } finally {
            images().free(pixels)
        }
    }

    private fun pixelDesc(width: Int, height: Int, settings: TextureImportSettings): TextureDesc =
        desc(width, height, settings.copy(compression = TextureCompression.NONE))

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