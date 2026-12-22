package com.pafoid.skate.engine.assets.video

import com.pafoid.skate.engine.render.video.JpegEncoder
import com.pafoid.skate.engine.render.video.MjpegAviEncoder
import com.pafoid.skate.engine.render.video.VideoPreset
import com.pafoid.skate.engine.render.video.VideoSpec
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.time.LocalDateTime

class DesktopVideoStoreTest {
    @TempDir
    lateinit var dir: File

    private val videos get() = File(dir, "Videos")
    private val cache get() = File(dir, "Cache")
    private val work get() = File(cache, "VideoExport")
    private val request = VideoRequest("Park", "avi", VideoPreset.SHARE, 30)
    private val baseName = "skate_park_2026-03-04_05-06-07"

    private fun store(game: String = "Skate", free: (File) -> Long = { Long.MAX_VALUE }) =
        DesktopVideoStore(game, videos, cache, { LocalDateTime.of(2026, 3, 4, 5, 6, 7) }, free)

    private fun VideoOutput.write(text: String = "video") = apply {
        file.writeText(text)
        audio.writeText("sound")
    }

    private fun files() = dir.walk().filter { it.isFile }.map { it.name }.sorted().toList()

    @Test
    fun Publish_RenamesThePartFile_AndLeavesNothingElse() {
        val output = store().begin(request).write()
        assertEquals(File(videos, "Skate/$baseName.avi.part"), output.file)
        assertFalse(File(videos, "Skate/$baseName.avi").exists(), "no video before it is complete")
        val published = output.publish()
        output.close()
        assertEquals("$baseName.avi", published.name)
        assertEquals("video", File(published.uri).readText())
        assertEquals(listOf("$baseName.avi"), files())
    }

    @Test
    fun Close_WithoutPublish_DeletesEverything() {
        assertThrows<IOException> { store().begin(request).use { it.write(); throw IOException("encoder failed") } }
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun Publish_RefusesAnUnwrittenOrClosedVideo() {
        store().begin(request).use { assertThrows<IOException> { it.publish() } }
        val closed = store().begin(request).write()
        closed.close()
        assertThrows<IllegalStateException> { closed.publish() }
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun Collision_NumbersTheName() {
        val names = List(3) { store().begin(request).write("take $it").publish().name }
        assertEquals(listOf("$baseName.avi", "$baseName-2.avi", "$baseName-3.avi"), names)
        assertEquals("take 0", File(videos, "Skate/$baseName.avi").readText())
    }

    @Test
    fun Collision_TwoRunningExportsGetTheirOwnFiles() {
        val first = store().begin(request).write("first")
        val second = store().begin(request).write("second")
        assertEquals("$baseName-2.avi", second.publish().name)
        assertEquals("$baseName.avi", first.publish().name)
        assertEquals("first", File(videos, "Skate/$baseName.avi").readText())
    }

    @Test
    fun Collision_AFileThatAppearsDuringTheExportIsKept() {
        val output = store().begin(request).write()
        val other = File(videos, "Skate/$baseName.avi").apply { writeText("other") }
        assertEquals("$baseName-2.avi", output.publish().name)
        assertEquals("other", other.readText())
    }

    @Test
    fun Leftovers_OfACrashAreDeleted_ButNotTheUsersFilesOrARunningExport() {
        val running = store().begin(request).write()
        val crashed = "skate_park_2026-01-01_00-00-00.avi"
        val folder = File(videos, "Skate")
        File(folder, "$crashed.part").writeText("half")
        File(work, "$crashed.wav").writeText("sound")
        File(work, "$crashed.lock").writeText("")
        File(work, "skate_2026-01-01_00-00-00.mp4.wav").writeText("sound")
        File(folder, "holiday.mp4.part").writeText("a download")
        File(folder, crashed).writeText("a finished video")
        store().deleteLeftovers()
        assertEquals(
            (listOf("lock", "part", "wav").map { "$baseName.avi.$it" } + "holiday.mp4.part" + crashed).sorted(),
            files(),
        )
        running.publish()
        assertEquals(listOf("holiday.mp4.part", crashed, "$baseName.avi").sorted(), files())
    }

    @Test
    fun Leftovers_AreDeletedByTheNextExport_AndLookingForThemCreatesNoFolder() {
        store().deleteLeftovers()
        assertFalse(videos.exists() || cache.exists())
        val part = File(videos, "Skate/$baseName.avi.part").apply { parentFile.mkdirs() }
        part.writeText("half")
        assertEquals("$baseName.avi", store().begin(request).write().publish().name)
        assertEquals(listOf("$baseName.avi"), files())
    }

    @Test
    fun Leftovers_OfALiveProcessAreKept_AndDeletedOnceItIsKilled() {
        store().begin(request).close()
        val name = "skate_park_2026-01-01_00-00-00.avi"
        val part = File(videos, "Skate/$name.part").apply { writeText("half") }
        val java = File(System.getProperty("java.home"), "bin/java").path
        val classPath = System.getProperty("java.class.path")
        val process = ProcessBuilder(java, "-cp", classPath, LockHolder::class.java.name, File(work, "$name.lock").path)
            .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        try {
            assertEquals("locked", process.inputStream.bufferedReader().readLine())
            store().deleteLeftovers()
            assertTrue(part.exists(), "another game's running export")
        } finally {
            process.destroyForcibly().waitFor()
        }
        store().deleteLeftovers()
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun HostileNames_StayInsideTheVideoFolder() {
        listOf("../../out", "..", "C:\\Windows", "CON", "Skate: \"2\"?", "/etc", "a/../../b").forEach { game ->
            val output = store(game).begin(request.copy(scene = "..\\..\\$game")).write()
            assertEquals(videos.canonicalFile, output.file.canonicalFile.parentFile.parentFile, game)
            assertEquals(work.canonicalFile, output.audio.canonicalFile.parentFile, game)
            val video = File(output.publish().uri).canonicalFile
            assertEquals(videos.canonicalFile, video.parentFile.parentFile, game)
        }
        assertEquals(setOf("Videos", "Cache"), dir.list().orEmpty().toSet())
    }

    @Test
    fun Space_IsCheckedBeforeAnyFileIsCreated() {
        val error = assertThrows<NotEnoughSpaceException> { store { 1_500_000L }.begin(request) }
        assertEquals(File(videos, "Skate"), error.folder)
        assertEquals(1_500_000L, error.freeBytes)
        assertEquals(request.reservedVideoBytes() + request.audioTrackBytes(), error.neededBytes)
        assertTrue(error.message.orEmpty().contains("needs about 5 MB and 1 MB is free"), error.message)
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun Space_IsCheckedOnTheCacheDiskToo() {
        val error = assertThrows<NotEnoughSpaceException> {
            store { if (it == work) 0L else Long.MAX_VALUE }.begin(request)
        }
        assertEquals(work, error.folder)
    }

    @Test
    fun Size_FollowsTheEncodersBitRate_OrMotionJpegsPixels() {
        val minute = VideoRequest("Park", "mp4", VideoPreset.SHARE, 60 * 30)
        assertEquals((12_192_000L / 8 * 60 * 1.5).toLong(), minute.reservedVideoBytes())
        assertEquals(60L * 192_000, minute.audioTrackBytes())
        assertTrue(minute.copy(extension = "avi").reservedVideoBytes() > 1.5 * 150_000_000)
    }

    @Test
    fun Encoder_WritesIntoTheOutput() {
        val encoder = MjpegAviEncoder(JpegEncoder { _, _, _, _ -> ByteArray(4) })
        val video = store().begin(request.copy(extension = encoder.fileExtension)).use { output ->
            encoder.open(VideoSpec(2, 2, 30, output.file))
            encoder.writeFrame(ByteBuffer.allocate(16))
            encoder.finish()
            output.publish()
        }
        assertEquals("RIFF", File(video.uri).readBytes().decodeToString(0, 4))
        store().begin(request).use { output ->
            encoder.open(VideoSpec(2, 2, 30, output.file))
            encoder.cancel()
        }
        assertEquals(listOf("$baseName.avi"), files())
    }
}

internal object LockHolder {
    @JvmStatic
    fun main(args: Array<String>) {
        checkNotNull(ExportLock.tryAcquire(File(args.single())))
        println("locked")
        Thread.sleep(60_000)
    }
}
