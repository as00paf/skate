package com.pafoid.skate.templates

import com.pafoid.skate.templates.TetrisBlockTexture.CELL
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import javax.imageio.ImageIO

class TetrisBlockTextureTest {

    private fun grey(rgb: Int) = rgb and 0xFF

    @Test
    fun TheTile_IsLitFromTheTopLeft_WithADarkSeam() {
        val mid = CELL / 2
        val seam = TetrisBlockTexture.shade(0, mid)
        val top = TetrisBlockTexture.shade(mid, 4)
        val left = TetrisBlockTexture.shade(4, mid)
        val right = TetrisBlockTexture.shade(CELL - 5, mid)
        val bottom = TetrisBlockTexture.shade(mid, CELL - 5)
        val face = TetrisBlockTexture.shade(mid, mid)
        assertTrue(seam < bottom && bottom < right && right < left && left < top, "$seam $bottom $right $left $top")
        assertTrue(face in bottom..top, "face $face")
    }

    @Test
    fun EveryCubeFace_GetsTheSameTile() {
        val image = TetrisBlockTexture.image()
        assertEquals(CELL * 3, image.width)
        assertEquals(CELL * 3, image.height)
        val samples = (0 until CELL step 7).flatMap { y -> (0 until CELL step 7).map { x -> x to y } }
        val cells = (0 until 3).flatMap { cy -> (0 until 3).map { cx -> cx * CELL to cy * CELL } }
        samples.forEach { (x, y) ->
            val first = image.getRGB(x, y)
            assertEquals(listOf(first), cells.map { (ox, oy) -> image.getRGB(ox + x, oy + y) }.distinct(), "at $x,$y")
            assertEquals(grey(first), grey(first shr 8), "grey at $x,$y")
        }
    }

    @Test
    fun Write_SavesAReadablePng() {
        val dir = Files.createTempDirectory("skate-tetris-block").toFile()
        try {
            val file = dir.resolve("Textures/TetrisBlock.png")
            TetrisBlockTexture.write(file)
            assertEquals(CELL * 3, ImageIO.read(file).width)
        } finally {
            dir.deleteRecursively()
        }
    }
}
