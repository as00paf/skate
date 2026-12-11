package com.pafoid.skate.engine.assets.cooked

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * KTX 2.0 files of ASTC 4x4 textures (AST-73): one 2D image, [Image.levels] mip levels from the largest, no
 * supercompression. The GL ES backend uploads the levels as they are; the desktop decodes them ([Astc.decode]).
 */
object Ktx2 {
    const val ASTC_4x4_UNORM = 157
    const val ASTC_4x4_SRGB = 158

    private val IDENTIFIER = byteArrayOf(0xAB.toByte(), 0x4B, 0x54, 0x58, 0x20, 0x32, 0x30, 0xBB.toByte(), 0x0D, 0x0A, 0x1A, 0x0A)
    private const val HEADER = 80
    private const val LEVEL_ENTRY = 24
    private const val DFD_SIZE = 44
    private const val KHR_DF_MODEL_ASTC = 162
    private const val TRANSFER_LINEAR = 1
    private const val TRANSFER_SRGB = 2

    class Image(val vkFormat: Int, val width: Int, val height: Int, val levels: List<ByteArray>) {
        val srgb: Boolean get() = vkFormat == ASTC_4x4_SRGB
        fun levelWidth(level: Int): Int = maxOf(1, width shr level)
        fun levelHeight(level: Int): Int = maxOf(1, height shr level)
    }

    fun isKtx2(bytes: ByteArray): Boolean = bytes.size >= IDENTIFIER.size && IDENTIFIER.indices.all { bytes[it] == IDENTIFIER[it] }

    fun encode(image: Image): ByteArray {
        require(image.vkFormat == ASTC_4x4_UNORM || image.vkFormat == ASTC_4x4_SRGB) { "ASTC 4x4 only" }
        require(image.levels.isNotEmpty())
        val n = image.levels.size
        val dfdAt = HEADER + LEVEL_ENTRY * n
        // Level data from the smallest, each aligned to the 16-byte block.
        val offsets = LongArray(n)
        var at = align(dfdAt + DFD_SIZE)
        for (level in n - 1 downTo 0) {
            offsets[level] = at.toLong()
            at = align(at + image.levels[level].size)
        }
        val b = ByteBuffer.allocate(at).order(ByteOrder.LITTLE_ENDIAN)
        b.put(IDENTIFIER)
        b.putInt(image.vkFormat).putInt(1).putInt(image.width).putInt(image.height)
        b.putInt(0).putInt(0).putInt(1).putInt(n).putInt(0)
        b.putInt(dfdAt).putInt(DFD_SIZE).putInt(0).putInt(0).putLong(0).putLong(0)
        for (level in 0 until n) {
            val size = image.levels[level].size.toLong()
            b.putLong(offsets[level]).putLong(size).putLong(size)
        }
        // Data format descriptor: one basic block with a single ASTC sample.
        b.putInt(DFD_SIZE)
        b.putInt(0)
        b.putInt(2 or (40 shl 16))
        b.put(KHR_DF_MODEL_ASTC.toByte()).put(1).put((if (image.srgb) TRANSFER_SRGB else TRANSFER_LINEAR).toByte()).put(0)
        b.put(3).put(3).put(0).put(0)
        b.put(Astc.BLOCK_BYTES.toByte()).put(ByteArray(7))
        b.putInt(127 shl 16).putInt(0).putInt(0).putInt(-1)
        for (level in 0 until n) b.put(offsets[level].toInt(), image.levels[level])
        return b.array()
    }

    /** An [IOException] for anything but an uncompressed 2D ASTC 4x4 KTX2 file. */
    fun decode(bytes: ByteArray): Image {
        if (!isKtx2(bytes)) throw IOException("not a KTX2 file")
        if (bytes.size < HEADER) throw IOException("KTX2 file is cut short")
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val format = b.getInt(12)
        if (format != ASTC_4x4_UNORM && format != ASTC_4x4_SRGB) throw IOException("KTX2 format $format is not ASTC 4x4")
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
            val expected = Astc.blocks(maxOf(1, width shr level), maxOf(1, height shr level)) * Astc.BLOCK_BYTES
            if (length != expected.toLong() || offset < 0 || offset + length > bytes.size) throw IOException("KTX2 level $level is out of bounds")
            bytes.copyOfRange(offset.toInt(), (offset + length).toInt())
        }
        return Image(format, width, height, levels)
    }

    private fun align(at: Int): Int = (at + 15) and 15.inv()
}
