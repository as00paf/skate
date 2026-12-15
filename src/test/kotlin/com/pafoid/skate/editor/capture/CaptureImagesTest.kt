package com.pafoid.skate.editor.capture

import com.pafoid.skate.engine.core.LoggerService.LogEntry
import com.pafoid.skate.engine.render.capture.CapturedFrame
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Random
import javax.imageio.ImageIO

class CaptureImagesTest {
    private fun frame(width: Int, height: Int, rgba: (x: Int, y: Int) -> Int): CapturedFrame {
        val bytes = ByteArray(width * height * 4)
        for (y in 0 until height) for (x in 0 until width) {
            val c = rgba(x, y)
            val i = (y * width + x) * 4
            bytes[i] = (c ushr 24).toByte(); bytes[i + 1] = (c ushr 16).toByte(); bytes[i + 2] = (c ushr 8).toByte(); bytes[i + 3] = c.toByte()
        }
        return CapturedFrame(width, height, bytes)
    }

    @Test
    fun WritePng_KeepsSizeAndPixels_TopRowFirst(@TempDir dir: File) {
        val f = frame(3, 2) { x, y -> if (x == 2 && y == 0) 0xFF0000FF.toInt() else 0x00FF00FF }
        val file = File(dir, "sub/shot.png")
        CaptureImages.writePng(f, file)
        val image = ImageIO.read(file)
        assertEquals(3 to 2, image.width to image.height)
        assertEquals(0xFF0000, image.getRGB(2, 0) and 0xFFFFFF, "red at the top right")
        assertEquals(0x00FF00, image.getRGB(0, 1) and 0xFFFFFF)
    }

    @Test
    fun Layout_IsANearSquareGrid_OfCellsKeepingTheAspect() {
        assertEquals(CaptureImages.SheetLayout(1, 1, 320, 180), CaptureImages.layout(1, 320, 180))
        assertEquals(CaptureImages.SheetLayout(2, 2, 480, 270), CaptureImages.layout(3, 1280, 720))
        assertEquals(CaptureImages.SheetLayout(3, 3, 480, 270), CaptureImages.layout(9, 1920, 1080))
        assertEquals(CaptureImages.SheetLayout(4, 4, 480, 270), CaptureImages.layout(13, 1280, 720), "at most 4 columns")
        val layout = CaptureImages.layout(3, 1280, 720)
        assertEquals(4 + 480 + 4 to 4, layout.origin(1))
        assertEquals(4 to 4 + 270 + CaptureImages.LABEL_HEIGHT + 4, layout.origin(2))
        assertEquals(2 * 480 + 3 * 4, layout.width)
        assertEquals(2 * (270 + CaptureImages.LABEL_HEIGHT) + 3 * 4, layout.height)
    }

    @Test
    fun Sheet_PlacesEachFrameInItsCell() {
        val red = frame(64, 36) { _, _ -> 0xFF0000FF.toInt() }
        val blue = frame(64, 36) { _, _ -> 0x0000FFFF }
        val sheet = CaptureImages.sheet(listOf(CaptureImages.Cell(red, "frame 0"), CaptureImages.Cell(blue, "frame 60")))
        val layout = CaptureImages.layout(2, 64, 36)
        assertEquals(layout.width to layout.height, sheet.width to sheet.height)
        val (x0, y0) = layout.origin(0)
        val (x1, y1) = layout.origin(1)
        assertEquals(0xFF0000, sheet.getRGB(x0 + 32, y0 + 18) and 0xFFFFFF)
        assertEquals(0x0000FF, sheet.getRGB(x1 + 32, y1 + 18) and 0xFFFFFF)
    }

    @Test
    fun Preview_KeepsSmallImages_AndShrinksLargeOnesUnderTheLimit(@TempDir dir: File) {
        val random = Random(7)
        val noisy = frame(800, 600) { _, _ -> (random.nextInt() or 0xFF) }
        val file = File(dir, "big.png").also { CaptureImages.writePng(noisy, it) }
        val bytes = file.readBytes()
        assertSame(bytes, CaptureImages.preview(bytes, bytes.size))
        val limit = bytes.size / 3
        val preview = CaptureImages.preview(bytes, limit)
        assertTrue(preview.size <= limit, "${preview.size} > $limit")
        val image = ImageIO.read(ByteArrayInputStream(preview))
        assertTrue(image.width < 800 && image.width * 3 == image.height * 4, "${image.width} x ${image.height}")
    }

    @Test
    fun Since_TakesTheEntriesAfterTheMark() {
        val a = LogEntry("a"); val b = LogEntry("b"); val c = LogEntry("c")
        assertEquals(listOf(c), GlRenderHost.since(listOf(a, b, c), b))
        assertEquals(listOf(a, b, c), GlRenderHost.since(listOf(a, b, c), null))
        assertEquals(listOf(b, c), GlRenderHost.since(listOf(b, c), LogEntry("a")), "the mark was trimmed away: everything")
        assertEquals("frame 60  1.00 s", GlRenderHost.label(60, 1f / 60f))
    }
}
