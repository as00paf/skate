package com.pafoid.skate.templates

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.min
import kotlin.math.roundToInt

internal object FallingBlockTexture {
    const val CELL = 64
    private const val SEAM = 2
    private const val BEVEL = 9

    fun write(file: File) {
        file.parentFile.mkdirs()
        ImageIO.write(image(), "png", file)
    }

    fun image(): BufferedImage = BufferedImage(CELL * 3, CELL * 3, BufferedImage.TYPE_INT_RGB).apply {
        for (y in 0 until height) for (x in 0 until width) {
            val v = (shade(x % CELL, y % CELL) * 255f).roundToInt().coerceIn(0, 255)
            setRGB(x, y, (v shl 16) or (v shl 8) or v)
        }
    }

    fun shade(x: Int, y: Int): Float {
        val left = x
        val top = y
        val right = CELL - 1 - x
        val bottom = CELL - 1 - y
        val edge = min(min(left, right), min(top, bottom))
        return when {
            edge < SEAM -> 0.28f
            edge < BEVEL -> when (edge) {
                top -> 1f
                left -> 0.92f
                right -> 0.62f
                else -> 0.5f
            }
            else -> {
                val t = (y - BEVEL).toFloat() / (CELL - 2 * BEVEL)
                val gloss = if (x + y < CELL * 0.55f) 0.06f else 0f
                0.86f - 0.14f * t + gloss
            }
        }
    }
}
