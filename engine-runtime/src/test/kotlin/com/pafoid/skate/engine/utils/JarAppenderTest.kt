package com.pafoid.skate.engine.utils

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.util.jar.Attributes
import java.util.jar.JarFile
import java.util.jar.JarOutputStream
import java.util.jar.Manifest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class JarAppenderTest {
    @TempDir
    lateinit var dir: File

    private fun sourceJar(extraEntries: Int = 0): File = File(dir, "source.jar").also { file ->
        val manifest = Manifest().apply {
            mainAttributes[Attributes.Name.MANIFEST_VERSION] = "1.0"
            mainAttributes[Attributes.Name.MAIN_CLASS] = "com.example.Main"
        }
        JarOutputStream(file.outputStream().buffered(), manifest).use { jar ->
            jar.putNextEntry(ZipEntry("com/example/Main.class")); jar.write(ByteArray(300) { it.toByte() }); jar.closeEntry()
            repeat(extraEntries) { i -> jar.putNextEntry(ZipEntry("e/$i")); jar.closeEntry() }
        }
    }

    private fun payload(size: Int) = File(dir, "game.bin").apply { writeBytes(ByteArray(size) { (it * 31 + 7).toByte() }) }

    private fun readAt(file: File, offset: Long, length: Int): ByteArray =
        RandomAccessFile(file, "r").use { raf -> ByteArray(length).also { raf.seek(offset); raf.readFully(it) } }

    @Test
    fun JarAppender_KeepsTheJarAndStoresThePackContiguouslyAtTheReturnedOffset() {
        val source = sourceJar()
        val bin = payload(100_000)
        val out = File(dir, "out.jar")
        val offsets = JarAppender.append(source, out, listOf(
            JarAddition.storedFile("skate-pack/game.bin", bin),
            JarAddition.deflated("skate-pack/index.json") { o -> "{\"at\":${o.getValue("skate-pack/game.bin")}}".toByteArray() },
        ))

        JarFile(out).use { jar ->
            assertEquals("com.example.Main", jar.manifest.mainAttributes.getValue(Attributes.Name.MAIN_CLASS))
            assertArrayEquals(ByteArray(300) { it.toByte() }, jar.getInputStream(jar.getEntry("com/example/Main.class")).readBytes())
            val packed = jar.getEntry("skate-pack/game.bin")
            assertEquals(ZipEntry.STORED, packed.method)
            assertArrayEquals(bin.readBytes(), jar.getInputStream(packed).readBytes())
            val index = jar.getInputStream(jar.getEntry("skate-pack/index.json")).readBytes().toString(Charsets.UTF_8)
            assertEquals("{\"at\":${offsets.getValue("skate-pack/game.bin")}}", index)
            assertEquals(ZipEntry.DEFLATED, jar.getEntry("skate-pack/index.json").method)
        }
        assertArrayEquals(bin.readBytes(), readAt(out, offsets.getValue("skate-pack/game.bin"), bin.length().toInt()))
    }

    @Test
    fun JarAppender_CopiesTheExistingEntriesByteForByte() {
        val source = sourceJar(extraEntries = 10)
        val out = File(dir, "out.jar")
        JarAppender.append(source, out, listOf(JarAddition.deflated("added.txt", "hi".toByteArray())))
        val cd = FileChannel.open(source.toPath(), StandardOpenOption.READ).use { JarAppender.centralDirectory(it) }
        assertArrayEquals(readAt(source, 0, cd.offset.toInt()), readAt(out, 0, cd.offset.toInt()))
        ZipFile(out).use { assertEquals(cd.entries + 1, it.size().toLong()) }
    }

    @Test
    fun JarAppender_WritesZip64WhenTheEntriesPassTheClassicLimit() {
        // With the manifest and the main class: 65,534 entries, the most a classic end record holds without ZIP64.
        val source = sourceJar(extraEntries = 65_532)
        val before = ZipFile(source).use { it.size() }
        assertEquals(65_534, before)
        val out = File(dir, "out.jar")
        val bin = payload(5000)
        val offsets = JarAppender.append(source, out, listOf(
            JarAddition.storedFile("p/game.bin", bin),
            JarAddition.deflated("p/a", "a".toByteArray()),
            JarAddition.deflated("p/b", "b".toByteArray()),
        ))
        ZipFile(out).use { zip ->
            assertEquals(before + 3, zip.size())
            assertArrayEquals(bin.readBytes(), zip.getInputStream(zip.getEntry("p/game.bin")).readBytes())
        }
        assertArrayEquals(bin.readBytes(), readAt(out, offsets.getValue("p/game.bin"), 5000))
    }

    @Test
    fun JarAppender_ReadsASourceThatIsAlreadyZip64() {
        val source = File(dir, "big.zip")
        ZipOutputStream(source.outputStream().buffered()).use { zip -> repeat(70_000) { i -> zip.putNextEntry(ZipEntry("e/$i")); zip.closeEntry() } }
        val out = File(dir, "out.jar")
        JarAppender.append(source, out, listOf(JarAddition.deflated("added.txt", "x".toByteArray())))
        ZipFile(out).use { zip ->
            assertEquals(70_001, zip.size())
            assertEquals("x", zip.getInputStream(zip.getEntry("added.txt")).readBytes().toString(Charsets.UTF_8))
        }
    }

    @Test
    fun JarAppender_RefusesAnEntryTheJarAlreadyHas() {
        val source = sourceJar()
        assertThrows(IOException::class.java) {
            JarAppender.append(source, File(dir, "out.jar"), listOf(JarAddition.deflated("com/example/Main.class", ByteArray(1))))
        }
    }

    @Test
    fun JarAppender_RefusesAZipWithDataInFront() {
        val source = sourceJar()
        val prefixed = File(dir, "prefixed.jar").apply { writeBytes(ByteArray(100) + source.readBytes()) }
        assertThrows(IOException::class.java) {
            JarAppender.append(prefixed, File(dir, "out.jar"), listOf(JarAddition.deflated("a", ByteArray(1))))
        }
    }
}
