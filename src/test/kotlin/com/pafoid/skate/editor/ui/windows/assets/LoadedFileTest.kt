package com.pafoid.skate.editor.ui.windows.assets

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class LoadedFileTest {

    private val dir: File = createTempDirectory("edt198loaded").toFile()

    @AfterEach
    fun cleanup() {
        dir.deleteRecursively()
    }

    @Test
    fun ReadsOnce_AgainWhenTheFileChangesOnDisk_OrAnotherFileIsShown() {
        val a = File(dir, "a.json").apply { writeText("1"); setLastModified(1_000) }
        val b = File(dir, "b.json").apply { writeText("2") }
        val loaded = LoadedFile()
        val reads = mutableListOf<String>()

        loaded.refresh(a, null) { reads += it }
        loaded.refresh(a, a) { reads += it }
        assertEquals(listOf("1"), reads)

        a.writeText("3")
        a.setLastModified(2_000)
        assertTrue(loaded.changedOnDisk(a))
        loaded.refresh(a, a) { reads += it }
        loaded.refresh(b, a) { reads += it }
        assertEquals(listOf("1", "3", "2"), reads)
    }

    @Test
    fun AnApplyMarksTheWrittenVersionAsRead() {
        val a = File(dir, "a.json").apply { writeText("1"); setLastModified(1_000) }
        val loaded = LoadedFile()
        loaded.refresh(a, null) { }

        a.writeText("2")
        a.setLastModified(2_000)
        loaded.saved(a)

        assertFalse(loaded.changedOnDisk(a))
        var read = false
        loaded.refresh(a, a) { read = true }
        assertFalse(read)
    }
}
