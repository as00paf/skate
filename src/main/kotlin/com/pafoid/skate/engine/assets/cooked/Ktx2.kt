package com.pafoid.skate.engine.assets.cooked

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * KTX 2.0 files of ASTC 4x4 (AST-73) and ETC2 (AST-76) textures: one 2D image, [Image.levels] mip levels from the
 * largest, no supercompression. The GL ES backend uploads the levels as they are ([glInternalFormat]); the desktop
 * decodes them ([Astc.decode], [Etc2.decode]).
 */
object Ktx2 {
    const val ETC2_RGB8_UNORM = 147
    const val ETC2_RGB8_SRGB = 148
    const val ETC2_RGBA8_UNORM = 151
    const val ETC2_RGBA8_SRGB = 152
    const val ASTC_4x4_UNORM = 157
    const val ASTC_4x4_SRGB = 158

    private val FORMATS = setOf(ETC2_RGB8_UNORM, ETC2_RGB8_SRGB, ETC2_RGBA8_UNORM, ETC2_RGBA8_SRGB, ASTC_4x4_UNORM, ASTC_4x4_SRGB)

    fun isAstc(vkFormat: Int): Boolean = vkFormat == ASTC_4x4_UNORM || vkFormat == ASTC_4x4_SRGB
    fun isEtc2(vkFormat: Int): Boolean = vkFormat in FORMATS && !isAstc(vkFormat)
    fun isSrgb(vkFormat: Int): Boolean = vkFormat == ASTC_4x4_SRGB || vkFormat == ETC2_RGB8_SRGB || vkFormat == ETC2_RGBA8_SRGB
    fun hasEtc2Alpha(vkFormat: Int): Boolean = vkFormat == ETC2_RGBA8_UNORM || vkFormat == ETC2_RGBA8_SRGB

    /** Bytes per 4x4 block. */
    fun blockBytes(vkFormat: Int): Int = when {
        isAstc(vkFormat) -> Astc.BLOCK_BYTES
        hasEtc2Alpha(vkFormat) -> Etc2.RGBA_BLOCK_BYTES
        else -> Etc2.RGB_BLOCK_BYTES
    }

    /** The GL ES 3.x `glCompressedTexImage2D` internal format of [vkFormat]. */
    fun glInternalFormat(vkFormat: Int): Int = when (vkFormat) {
        ETC2_RGB8_UNORM -> 0x9274 // GL_COMPRESSED_RGB8_ETC2
        ETC2_RGB8_SRGB -> 0x9275 // GL_COMPRESSED_SRGB8_ETC2
        ETC2_RGBA8_UNORM -> 0x9278 // GL_COMPRESSED_RGBA8_ETC2_EAC
        ETC2_RGBA8_SRGB -> 0x9279 // GL_COMPRESSED_SRGB8_ALPHA8_ETC2_EAC
        ASTC_4x4_UNORM -> 0x93B0 // GL_COMPRESSED_RGBA_ASTC_4x4_KHR
        ASTC_4x4_SRGB -> 0x93D0 // GL_COMPRESSED_SRGB8_ALPHA8_ASTC_4x4_KHR
        else -> throw IllegalArgumentException("KTX2 format $vkFormat")
    }

    private val IDENTIFIER = byteArrayOf(0xAB.toByte(), 0x4B, 0x54, 0x58, 0x20, 0x32, 0x30, 0xBB.toByte(), 0x0D, 0x0A, 0x1A, 0x0A)
    private const val HEADER = 80
    private const val LEVEL_ENTRY = 24
    private const val KHR_DF_MODEL_ETC2 = 161
    private const val KHR_DF_MODEL_ASTC = 162
    private const val CHANNEL_ETC2_COLOR = 2
    private const val CHANNEL_ETC2_ALPHA = 15
    private const val TRANSFER_LINEAR = 1
    private const val TRANSFER_SRGB = 2

    class Image(val vkFormat: Int, val width: Int, val height: Int, val levels: List<ByteArray>) {
        val srgb: Boolean get() = isSrgb(vkFormat)
        fun levelWidth(level: Int): Int = maxOf(1, width shr level)
        fun levelHeight(level: Int): Int = maxOf(1, height shr level)
    }

    fun isKtx2(bytes: ByteArray): Boolean = bytes.size >= IDENTIFIER.size && IDENTIFIER.indices.all { bytes[it] == IDENTIFIER[it] }

    fun encode(image: Image): ByteArray {
        require(image.vkFormat in FORMATS) { "KTX2 format ${image.vkFormat} is not ASTC 4x4 or ETC2" }
        require(image.levels.isNotEmpty())
        val n = image.levels.size
        val dfdAt = HEADER + LEVEL_ENTRY * n
        // One sample per channel group: ASTC has one, ETC2 RGB8 one (colour), ETC2 RGBA8 two (alpha block, colour block).
        val samples = if (hasEtc2Alpha(image.vkFormat)) 2 else 1
        val dfdSize = 4 + 24 + 16 * samples
        // Level data from the smallest, each aligned to 16 bytes (a multiple of every block size).
        val offsets = LongArray(n)
        var at = align(dfdAt + dfdSize)
        for (level in n - 1 downTo 0) {
            offsets[level] = at.toLong()
            at = align(at + image.levels[level].size)
        }
        val b = ByteBuffer.allocate(at).order(ByteOrder.LITTLE_ENDIAN)
        b.put(IDENTIFIER)
        b.putInt(image.vkFormat).putInt(1).putInt(image.width).putInt(image.height)
        b.putInt(0).putInt(0).putInt(1).putInt(n).putInt(0)
        b.putInt(dfdAt).putInt(dfdSize).putInt(0).putInt(0).putLong(0).putLong(0)
        for (level in 0 until n) {
            val size = image.levels[level].size.toLong()
            b.putLong(offsets[level]).putLong(size).putLong(size)
        }
        // Data format descriptor: one basic block.
        val astc = isAstc(image.vkFormat)
        val blockBytes = blockBytes(image.vkFormat)
        b.putInt(dfdSize)
        b.putInt(0)
        b.putInt(2 or ((dfdSize - 4) shl 16))
        b.put((if (astc) KHR_DF_MODEL_ASTC else KHR_DF_MODEL_ETC2).toByte()).put(1)
        b.put((if (image.srgb) TRANSFER_SRGB else TRANSFER_LINEAR).toByte()).put(0)
        b.put(3).put(3).put(0).put(0)
        b.put(blockBytes.toByte()).put(ByteArray(7))
        when {
            astc -> sample(b, 0, 128, 0)
            samples == 2 -> { sample(b, 0, 64, CHANNEL_ETC2_ALPHA); sample(b, 64, 64, CHANNEL_ETC2_COLOR) }
            else -> sample(b, 0, 64, CHANNEL_ETC2_COLOR)
        }
        for (level in 0 until n) b.put(offsets[level].toInt(), image.levels[level])
        return b.array()
    }

    /** An [IOException] for anything but an uncompressed 2D ASTC 4x4 or ETC2 (RGB8, RGBA8) KTX2 file. */
    fun decode(bytes: ByteArray): Image {
        if (!isKtx2(bytes)) throw IOException("not a KTX2 file")
        if (bytes.size < HEADER) throw IOException("KTX2 file is cut short")
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val format = b.getInt(12)
        if (format !in FORMATS) throw IOException("KTX2 format $format is not ASTC 4x4 or ETC2")
        val width = b.getInt(20)
        val height = b.getInt(24)
        val depth = b.getInt(28)
        val faces = b.getInt(36)
        val count = b.getInt(40)
        if (b.getInt(44) != 0) throw IOException("supercompressed KTX2 is not read")
        if (width <= 0 || height <= 0 || depth != 0 || faces != 1 || count !in 1..16) throw IOException("KTX2 is not a single 2D image")
        if (bytes.size < HEADER + LEVEL_ENTRY * count) throw IOException("KTX2 file is cut short")
        val levels = List(count) { level ->
            val entry = HEADER + LEVEL_ENTRY * level
            val offset = b.getLong(entry)
            val length = b.getLong(entry + 8)
            val expected = Astc.blocks(maxOf(1, width shr level), maxOf(1, height shr level)) * blockBytes(format)
            if (length != expected.toLong() || offset < 0 || offset + length > bytes.size) throw IOException("KTX2 level $level is out of bounds")
            bytes.copyOfRange(offset.toInt(), (offset + length).toInt())
        }
        return Image(format, width, height, levels)
    }

    private fun sample(b: ByteBuffer, bitOffset: Int, bitLength: Int, channel: Int) {
        b.putInt(bitOffset or ((bitLength - 1) shl 16) or (channel shl 24)).putInt(0).putInt(0).putInt(-1)
    }

    private fun align(at: Int): Int = (at + 15) and 15.inv()
}
