package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.assets.serialization.REPLACE_RETRY_DELAYS_MS
import com.pafoid.skate.engine.assets.serialization.replaceWithRetry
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

    private fun write(file: File, move: (Path, Path) -> Unit) =
        SceneWriter.writeAtomically(file, "new") { temp, target -> replaceWithRetry(temp, target, move, sleeps::add) }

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
        write(file, failing(2) { AccessDeniedException(file.path) })
        assertEquals("new", file.readText())
        assertEquals(listOf(20L, 40L), sleeps)
        assertFalse(File(dir, "Level.scene.tmp").exists())
    }

    @Test
    fun AnyFileSystemError_IsRetried() {
        val file = File(dir, "Level.scene")
        write(file, failing(1) { FileSystemException(file.path, null, "in use") })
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
            write(file) { _, _ -> tempSeen += temp.exists(); throw error }
        }
        assertSame(error, thrown)
        assertEquals(REPLACE_RETRY_DELAYS_MS.size + 1, tempSeen.size)
        assertEquals(List(tempSeen.size) { true }, tempSeen)
        assertEquals(listOf(20L, 40L, 80L, 160L, 320L), sleeps)
        assertFalse(temp.exists())
        assertEquals("old", file.readText())
    }

    @Test
    fun AMissingTempFile_OrAnotherError_IsNotRetried() {
        val file = File(dir, "Level.scene")
        assertThrows<NoSuchFileException> {
            write(file) { from, _ -> throw NoSuchFileException(from.toString()) }
        }
        assertThrows<IOException> {
            write(file) { _, _ -> throw IOException("disk") }
        }
        assertEquals(emptyList<Long>(), sleeps)
        assertFalse(File(dir, "Level.scene.tmp").exists())
    }
}
