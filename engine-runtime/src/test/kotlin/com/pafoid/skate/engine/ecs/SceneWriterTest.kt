package com.pafoid.skate.engine.ecs

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.CompletionException

class SceneWriterTest {
    @TempDir
    lateinit var dir: File

    private val sleeps = mutableListOf<Long>()

    private fun realMove(from: Path, to: Path) {
        Files.move(from, to, StandardCopyOption.REPLACE_EXISTING)
    }

    private fun failing(times: Int, error: () -> Exception): (Path, Path) -> Unit {
        var left = times
        return { from, to -> if (left-- > 0) throw error() else realMove(from, to) }
    }

    @Test
    fun TheTextIsBuiltOnTheWriterThread_AndItsErrorFailsTheSave() {
        var thread = ""
        val written = mutableListOf<String>()
        val writer = SceneWriter { _, text -> written += text }
        writer.submit(File("a")) { thread = Thread.currentThread().name; "text" }.join()
        assertEquals(SceneWriter.THREAD_NAME, thread)
        assertThrows<CompletionException> { writer.submit(File("b")) { error("no text") }.join() }
        assertEquals(listOf("text"), written)
    }

    @Test
    fun TargetHeldOpenBriefly_TheSaveStillLands() {
        val file = File(dir, "Level.scene").apply { writeText("old") }
        val held = FileInputStream(file)
        val releaser = Thread { Thread.sleep(100); held.close() }.apply { start() }
        try {
            SceneWriter.writeAtomically(file, "new")
        } finally {
            releaser.join()
            held.close()
        }
        assertEquals("new", file.readText())
        assertFalse(File(dir, "Level.scene.tmp").exists())
    }

    @Test
    fun SharingErrors_AreRetriedWithGrowingWaits_ThenTheSaveLands() {
        val file = File(dir, "Level.scene").apply { writeText("old") }
        SceneWriter.writeAtomically(file, "new", failing(2) { AccessDeniedException(file.path) }, sleeps::add)
        assertEquals("new", file.readText())
        assertEquals(listOf(20L, 40L), sleeps)
        assertFalse(File(dir, "Level.scene.tmp").exists())
    }

    @Test
    fun AnyFileSystemError_IsRetried() {
        val file = File(dir, "Level.scene")
        SceneWriter.writeAtomically(file, "new", failing(1) { FileSystemException(file.path, null, "in use") }, sleeps::add)
        assertEquals("new", file.readText())
        assertEquals(listOf(20L), sleeps)
    }

    @Test
    fun StillLockedAfterTheLastAttempt_ThrowsAndDeletesTheTempFileOnlyThen() {
        val file = File(dir, "Level.scene").apply { writeText("old") }
        val temp = File(dir, "Level.scene.tmp")
        val tempSeen = mutableListOf<Boolean>()
        val error = AccessDeniedException(file.path)
        val thrown = assertThrows<AccessDeniedException> {
            SceneWriter.writeAtomically(file, "new", { _, _ -> tempSeen += temp.exists(); throw error }, sleeps::add)
        }
        assertSame(error, thrown)
        assertEquals(SceneWriter.RETRY_DELAYS_MS.size + 1, tempSeen.size)
        assertEquals(List(tempSeen.size) { true }, tempSeen)
        assertEquals(listOf(20L, 40L, 80L, 160L, 320L), sleeps)
        assertFalse(temp.exists())
        assertEquals("old", file.readText())
    }

    @Test
    fun AMissingTempFile_OrAnotherError_IsNotRetried() {
        val file = File(dir, "Level.scene")
        assertThrows<NoSuchFileException> {
            SceneWriter.writeAtomically(file, "new", { from, _ -> throw NoSuchFileException(from.toString()) }, sleeps::add)
        }
        assertThrows<IOException> {
            SceneWriter.writeAtomically(file, "new", { _, _ -> throw IOException("disk") }, sleeps::add)
        }
        assertEquals(emptyList<Long>(), sleeps)
        assertFalse(File(dir, "Level.scene.tmp").exists())
    }
}
