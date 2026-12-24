package com.pafoid.skate.templates

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.floor

class FpsArenaBarrelTest {
    @Test
    fun Barrel_TakesItsColoursFromItsTexture_YellowBandOnRed(@TempDir assets: File) {
        FpsArenaModels.write(assets)
        val lines = File(assets, "Models/${FpsArenaModels.BARREL}").readLines()
        val vertices = lines.numbers("v")
        val uvs = lines.numbers("vt")
        val texture = ImageIO.read(File(assets, "Textures/${FpsArenaModels.BARREL_TEXTURE}"))

        assertEquals(vertices.size, uvs.size)
        assertTrue(vertices.all { it.drop(3) == listOf(1f, 1f, 1f) }, "runtime pieces lose vertex colours")
        val yellow = vertices.zip(uvs)
            .filter { (_, uv) -> texture.isYellow(uv[0], uv[1]) }
            .map { (vertex, _) -> vertex[1] }
        assertTrue(yellow.containsAll(listOf(-BAND, BAND)), "$yellow")
        assertTrue(yellow.all { abs(it) <= BAND + SLOPE }, "only the band is yellow: $yellow")
    }

    private fun List<String>.numbers(tag: String) =
        filter { it.startsWith("$tag ") }.map { line -> line.split(" ").drop(1).map(String::toFloat) }

    private fun BufferedImage.isYellow(u: Float, v: Float): Boolean {
        val x = ((u - floor(u)) * width).toInt().coerceAtMost(width - 1)
        val y = ((1f - (v - floor(v))) * height).toInt().coerceAtMost(height - 1)
        return Color(getRGB(x, y)).green > 150
    }

    private companion object {
        const val BAND = 0.11f
        const val SLOPE = 0.021f
    }
}
