package com.pafoid.skate.engine.utils

import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.imageio.ImageIO

/**
 * Writes Windows `.ico` files for the exported game's `.exe` (AST-31). Every size is stored as a PNG entry (allowed
 * since Windows Vista), scaled from one source image, so a project icon of any size gives a sharp icon in Explorer,
 * the taskbar and the title bar.
 */
object IcoWriter {
    /** The sizes Windows asks an exe icon for, from the small title-bar icon up to the large Explorer view. */
    val SIZES = listOf(16, 24, 32, 48, 64, 128, 256)

    private const val HEADER_BYTES = 6
    private const val ENTRY_BYTES = 16

    /** The `.ico` of [file] (PNG, JPEG, BMP or GIF), or null when it is not an image ImageIO can read. */
    fun fromFile(file: File, sizes: List<Int> = SIZES): ByteArray? =
        runCatching { ImageIO.read(file) }.getOrNull()?.let { fromImage(it, sizes) }

    /** The `.ico` holding [image] scaled to each of [sizes] (1..256 pixels, square). */
    fun fromImage(image: BufferedImage, sizes: List<Int> = SIZES): ByteArray {
        require(sizes.isNotEmpty() && sizes.all { it in 1..256 }) { "Icon sizes must be 1..256: $sizes" }
        return write(sizes.distinct().map { it to png(scale(image, it)) })
    }

    /** An `.ico` of already encoded PNG [entries] (size to PNG bytes). */
    fun write(entries: List<Pair<Int, ByteArray>>): ByteArray {
        val dataStart = HEADER_BYTES + ENTRY_BYTES * entries.size
        val buffer = ByteBuffer.allocate(dataStart + entries.sumOf { it.second.size }).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putShort(0).putShort(1).putShort(entries.size.toShort()) // reserved, type 1 = icon, count
        var offset = dataStart
        entries.forEach { (size, png) ->
            val dim = if (size >= 256) 0 else size // 0 means 256 in the directory
            buffer.put(dim.toByte()).put(dim.toByte()).put(0).put(0) // width, height, palette, reserved
            buffer.putShort(1).putShort(32).putInt(png.size).putInt(offset) // planes, bits per pixel, bytes, offset
            offset += png.size
        }
        entries.forEach { buffer.put(it.second) }
        return buffer.array()
    }

    private fun scale(source: BufferedImage, size: Int): BufferedImage {
        val target = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val g = target.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            // Keep the aspect ratio: a non-square source is centred on a transparent square.
            val ratio = minOf(size.toDouble() / source.width, size.toDouble() / source.height)
            val w = maxOf(1, (source.width * ratio).toInt())
            val h = maxOf(1, (source.height * ratio).toInt())
            g.drawImage(source, (size - w) / 2, (size - h) / 2, w, h, null)
        } finally {
            g.dispose()
        }
        return target
    }

    private fun png(image: BufferedImage): ByteArray =
        ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
}
