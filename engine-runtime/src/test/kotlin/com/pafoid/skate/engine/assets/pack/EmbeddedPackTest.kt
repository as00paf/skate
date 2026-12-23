package com.pafoid.skate.engine.assets.pack

import com.pafoid.skate.engine.utils.JarAddition
import com.pafoid.skate.engine.utils.JarAppender
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EmbeddedPackTest {
    @TempDir
    lateinit var dir: File

    private val packBytes = ByteArray(10_000) { (it % 251).toByte() }

    private fun gameJar(): File = File(dir, "skate-game.jar").also { f ->
        ZipOutputStream(f.outputStream()).use { zip -> zip.putNextEntry(ZipEntry("Main.class")); zip.write(ByteArray(500) { 1 }); zip.closeEntry() }
    }

    private fun embedded(offsetShift: Long = 0, debug: Boolean = false): File {
        val bin = File(dir, "game.bin").apply { writeBytes(packBytes) }
        val out = File(dir, "Game.jar")
        JarAppender.append(gameJar(), out, listOf(
            JarAddition.storedFile(EmbeddedPack.BIN, bin),
            JarAddition.deflated(EmbeddedPack.SETTINGS, "{\"locale\":\"fr\"}".toByteArray()),
            JarAddition.deflated(EmbeddedPack.INDEX) { o ->
                EmbeddedPack.encode(EmbeddedPack.Index(binOffset = o.getValue(EmbeddedPack.BIN) + offsetShift, binLength = bin.length(), debug = debug))
            },
        ))
        return out
    }

    @Test
    fun EmbeddedPack_ReadsThePackInPlaceInsideTheJar() {
        val jar = embedded(debug = true)
        val index = EmbeddedPack.index(jar).orFail()
        assertTrue(index.debug)
        EmbeddedPack.open(jar, index).use { source ->
            assertEquals(packBytes.size.toLong(), source.size)
            assertArrayEquals(packBytes.copyOfRange(4000, 4100), source.read(4000, 100))
            assertEquals(100L + 64, source.bytesRead, "only the head check and the asked range are read")
        }
        val settings = EmbeddedPack.entry(jar, EmbeddedPack.SETTINGS).orFail()
        assertEquals("{\"locale\":\"fr\"}", settings.toString(Charsets.UTF_8))
    }

    @Test
    fun EmbeddedPack_APlainJarOrANonZipHasNoPack() {
        assertNull(EmbeddedPack.index(gameJar()))
        assertNull(EmbeddedPack.index(File(dir, "text.jar").apply { writeText("jar") }))
        assertNull(EmbeddedPack.index(File(dir, "missing.jar")))
    }

    @Test
    fun EmbeddedPack_AWrongOffsetFailsWhenOpened() {
        val jar = embedded(offsetShift = 1)
        assertThrows(IOException::class.java) { EmbeddedPack.open(jar, EmbeddedPack.index(jar).orFail()) }
    }

    @Test
    fun FileChannelPackSource_ReadsOnlyInsideItsWindow() {
        val file = File(dir, "data").apply { writeBytes(ByteArray(100) { it.toByte() }) }
        FileChannelPackSource(file, baseOffset = 10, windowLength = 20).use { source ->
            assertEquals(20L, source.size)
            assertArrayEquals(byteArrayOf(10, 11, 12), source.read(0, 3))
            assertArrayEquals(byteArrayOf(29), source.read(19, 1))
            assertThrows(IllegalArgumentException::class.java) { source.read(19, 2) }
        }
        FileChannelPackSource(file, baseOffset = 90).use { assertEquals(10L, it.size) }
        assertThrows(IOException::class.java) { FileChannelPackSource(file, baseOffset = 90, windowLength = 20) }
    }
}
