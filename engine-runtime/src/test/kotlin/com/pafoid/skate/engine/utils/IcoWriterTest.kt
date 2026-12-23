package com.pafoid.skate.engine.utils

import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.imageio.ImageIO

class IcoWriterTest {
    @TempDir
    lateinit var dir: File

    private val pngSignature = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())

    private data class Entry(val width: Int, val height: Int, val bits: Int, val bytes: ByteArray)

    private fun parse(ico: ByteArray): List<Entry> {
        val b = ByteBuffer.wrap(ico).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0, b.short.toInt(), "reserved")
        assertEquals(1, b.short.toInt(), "type icon")
        val count = b.short.toInt()
        return List(count) {
            val w = b.get().toInt() and 0xFF
            val h = b.get().toInt() and 0xFF
            b.get(); b.get()
            assertEquals(1, b.short.toInt(), "planes")
            val bits = b.short.toInt()
            val size = b.int
            val offset = b.int
            Entry(if (w == 0) 256 else w, if (h == 0) 256 else h, bits, ico.copyOfRange(offset, offset + size))
        }
    }

    private fun image(w: Int, h: Int) = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB).apply {
        for (x in 0 until w) for (y in 0 until h) setRGB(x, y, 0xFFFF0000.toInt())
    }

    @Test
    fun FromImage_WritesOnePngEntryPerSizeWith256StoredAsZero() {
        val entries = parse(IcoWriter.fromImage(image(512, 512)))
        assertEquals(IcoWriter.SIZES, entries.map { it.width })
        entries.forEach { e ->
            assertEquals(e.width, e.height)
            assertEquals(32, e.bits)
            assertArrayEquals(pngSignature, e.bytes.copyOfRange(0, 4))
            val decoded = ImageIO.read(e.bytes.inputStream())
            assertEquals(e.width, decoded.width, "PNG is scaled to its directory size")
            assertEquals(e.width, decoded.height)
        }
    }

    @Test
    fun FromImage_NonSquareSourceIsCentredOnTransparentSquare() {
        val entry = parse(IcoWriter.fromImage(image(64, 32), listOf(32))).single()
        val decoded = ImageIO.read(entry.bytes.inputStream())
        assertEquals(0, decoded.getRGB(16, 0) ushr 24, "top band stays transparent")
        assertEquals(0xFF, decoded.getRGB(16, 16) ushr 24, "the image fills the middle")
    }

    @Test
    fun FromImage_RejectsSizesWindowsCannotStore() {
        assertThrows<IllegalArgumentException> { IcoWriter.fromImage(image(8, 8), listOf(512)) }
        assertThrows<IllegalArgumentException> { IcoWriter.fromImage(image(8, 8), emptyList()) }
    }

    @Test
    fun FromFile_ReadsAPngAndReturnsNullForAnythingElse() {
        val png = File(dir, "icon.png").also { ImageIO.write(image(20, 20), "png", it) }
        assertEquals(IcoWriter.SIZES.size, parse(IcoWriter.fromFile(png).orFail()).size)
        assertNull(IcoWriter.fromFile(File(dir, "bad.png").apply { writeText("not an image") }))
        assertNull(IcoWriter.fromFile(File(dir, "missing.png")))
    }

    @Test
    fun Write_OffsetsPointPastTheDirectoryInOrder() {
        val a = byteArrayOf(1, 2, 3)
        val b = byteArrayOf(4, 5)
        val ico = IcoWriter.write(listOf(16 to a, 256 to b))
        assertEquals(6 + 2 * 16 + 5, ico.size)
        val entries = parse(ico)
        assertArrayEquals(a, entries[0].bytes)
        assertArrayEquals(b, entries[1].bytes)
        assertTrue(entries[1].width == 256)
    }
}
