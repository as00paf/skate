package com.pafoid.skate.templates

import org.joml.Vector3f
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

internal object MarbleRunTextures {
    const val STONE_SIZE = 512
    private const val TILE = STONE_SIZE / 2
    private const val BUMP = 1.6f

    fun write(stone: File, stoneNormal: File, marble: File) {
        stone.parentFile.mkdirs()
        ImageIO.write(stone(), "png", stone)
        ImageIO.write(stoneNormal(), "png", stoneNormal)
        ImageIO.write(marble(), "png", marble)
    }

    fun stone(): BufferedImage = square { x, y ->
        val shade = 0.8f + 0.1f * ValueNoise.hash(x / TILE, y / TILE, 9) + 0.22f * (grain(x, y) - 0.5f)
        Vector3f(1f, 0.985f, 0.96f).mul(shade * (0.76f + 0.24f * groove(x, y)))
    }

    fun stoneNormal(): BufferedImage = normals { x, y -> 0.6f * groove(x, y) + 0.3f * grain(x, y) }

    fun normals(relief: (Int, Int) -> Float): BufferedImage {
        val heights = FloatArray(STONE_SIZE * STONE_SIZE) { relief(it % STONE_SIZE, it / STONE_SIZE) }
        fun height(x: Int, y: Int) = heights[Math.floorMod(y, STONE_SIZE) * STONE_SIZE + Math.floorMod(x, STONE_SIZE)]
        return square { x, y ->
            val dx = (height(x + 1, y) - height(x - 1, y)) * BUMP
            val dy = (height(x, y + 1) - height(x, y - 1)) * BUMP
            Vector3f(-dx, dy, 1f).normalize().mul(0.5f).add(0.5f, 0.5f, 0.5f)
        }
    }

    fun marble(): BufferedImage = image(STONE_SIZE, STONE_SIZE / 2) { x, y ->
        val u = x.toFloat() / STONE_SIZE
        val v = 2f * y / STONE_SIZE
        val turns = 3f * u + 1.6f * v + 1.1f * ValueNoise.fractal(u, v, 4, 21, 4)
        val swirl = 0.5f + 0.5f * sin(2f * PI.toFloat() * turns)
        val vein = ValueNoise.smooth(((swirl - 0.62f) / 0.16f).coerceIn(0f, 1f))
        val shadow = ((0.22f - swirl) / 0.16f).coerceIn(0f, 1f)
        Vector3f(0.92f, 0.376f, 0.063f).lerp(
            Vector3f(0.47f, 0.094f, 0.04f), shadow,
        ).lerp(Vector3f(1f, 0.925f, 0.77f), vein)
    }

    fun square(color: (Int, Int) -> Vector3f): BufferedImage = image(STONE_SIZE, STONE_SIZE, color)

    private fun image(width: Int, height: Int, color: (Int, Int) -> Vector3f): BufferedImage =
        BufferedImage(width, height, BufferedImage.TYPE_INT_RGB).apply {
            for (y in 0 until height) for (x in 0 until width) {
                val c = color(x, y)
                setRGB(x, y, (byte(c.x) shl 16) or (byte(c.y) shl 8) or byte(c.z))
            }
        }

    private fun byte(v: Float) = (v * 255f).roundToInt().coerceIn(0, 255)

    fun grain(x: Int, y: Int) = ValueNoise.fractal(x.toFloat() / STONE_SIZE, y.toFloat() / STONE_SIZE, 8, 3, 5)

    private fun groove(x: Int, y: Int): Float {
        val edge = minOf(minOf(x % TILE, TILE - 1 - x % TILE), minOf(y % TILE, TILE - 1 - y % TILE))
        return ((edge - 0.5f) / 4f).coerceIn(0f, 1f)
    }
}
