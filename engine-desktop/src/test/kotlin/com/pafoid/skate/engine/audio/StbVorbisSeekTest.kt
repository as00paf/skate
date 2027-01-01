package com.pafoid.skate.engine.audio

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class StbVorbisSeekTest {
    private val song = sequenceOf("../$SONG", SONG).first { File(it).isFile }

    @Test
    fun Seek_ReadsOnExactlyAtTheFrame_AndRefusesPastTheEnd() {
        StbVorbisDecoder(song).use { read ->
            StbVorbisDecoder(song).use { sought ->
                val chunk = ShortArray(FRAMES * read.channels)
                repeat(CHUNKS) { read.read(chunk) }
                read.read(chunk)
                assertTrue(sought.seek(CHUNKS * FRAMES.toLong()))
                val there = ShortArray(chunk.size)
                sought.read(there)
                assertArrayEquals(chunk, there)
                assertFalse(sought.seek(Int.MAX_VALUE.toLong()))
            }
        }
    }

    private companion object {
        const val SONG = "assets/Sounds/Music/neon_arcade_nights.ogg"
        const val FRAMES = 4096
        const val CHUNKS = 100
    }
}
