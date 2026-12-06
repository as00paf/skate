package com.pafoid.skate.engine.utils

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class HashingTest {
    @TempDir
    lateinit var tmp: File

    @Test
    fun Hashing_KnownDigestsOfTextAndBytes() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Hashing.sha256("abc"))
        assertEquals(Hashing.sha256("abc"), Hashing.sha256("abc".toByteArray()))
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", Hashing.sha1("abc"))
    }

    @Test
    fun Hashing_FilesAreStreamedToTheSameDigestAsTheirBytes() {
        val bytes = ByteArray(200_000) { (it % 251).toByte() }
        val file = File(tmp, "big.bin").apply { writeBytes(bytes) }
        assertEquals(Hashing.sha256(bytes), Hashing.sha256(file))
        assertEquals("900150983cd24fb0d6963f7d28e17f72", Hashing.md5(File(tmp, "abc.txt").apply { writeText("abc") }))
    }

    @Test
    fun Hashing_CopyWithSha256CopiesAndHashesInOnePass() {
        val source = File(tmp, "src.bin").apply { writeBytes(ByteArray(100_000) { it.toByte() }) }
        val target = File(tmp, "dst.bin")
        val hash = Hashing.copyWithSha256(source, target)
        assertEquals(source.readBytes().toList(), target.readBytes().toList())
        assertEquals(Hashing.sha256(source), hash)
    }
}
