package com.pafoid.skate.android.video

import com.pafoid.skate.engine.assets.video.NotEnoughSpaceException
import com.pafoid.skate.engine.assets.video.VideoRequest
import com.pafoid.skate.engine.render.video.VideoPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.net.URI
import java.time.LocalDateTime

class AndroidVideoStoreTest {
    @get:Rule
    val temp = TemporaryFolder()

    private inner class Gallery : VideoGallery {
        val pending = sortedMapOf<Long, File>()
        val videos = sortedMapOf<Long, String>()
        private var next = 1L

        override val folder = File("Movies/My Game")
        override var freeBytes = Long.MAX_VALUE

        override fun reserve(name: String): VideoGallery.Entry {
            val id = next++
            val file = temp.newFile(".pending-$id-$name")
            pending[id] = file
            return VideoGallery.Entry(id, file, URI("content://media/$id"))
        }

        override fun unfinished() = pending.keys.toList()

        override fun publish(id: Long): String {
            val file = checkNotNull(pending.remove(id))
            return file.name.substringAfter("$id-").also { videos[id] = it }
        }

        override fun delete(id: Long) {
            pending.remove(id)?.delete()
            videos.remove(id)
        }
    }

    private val gallery by lazy { Gallery() }
    private val work by lazy { File(temp.root, "cache/VideoExport") }
    private val running = HashSet<Long>()
    private val request = VideoRequest("Main Scene", "mp4", VideoPreset.SHARE, frames = 300)
    private lateinit var store: AndroidVideoStore

    @Before
    fun setUp() {
        store = store()
    }

    private fun store(running: MutableSet<Long> = this.running, workSpace: Long = Long.MAX_VALUE) =
        AndroidVideoStore("My Game", gallery, work, { LocalDateTime.of(2026, 12, 22, 9, 5, 7) }, running) { workSpace }

    @Test
    fun aPublishedVideo_getsItsNameAndUri_andItsSoundTrackIsDeleted() {
        val output = store.begin(request)
        output.file.writeText("video")
        output.audio.writeText("sound")
        assertTrue(gallery.videos.isEmpty())

        val published = output.publish()
        output.close()
        assertEquals("my-game_main-scene_2026-12-22_09-05-07.mp4", published.name)
        assertEquals(URI("content://media/1"), published.uri)
        assertEquals(mapOf(1L to published.name), gallery.videos)
        assertFalse(output.audio.exists())
        assertTrue(running.isEmpty())
        assertThrows(IllegalStateException::class.java) { output.publish() }
    }

    @Test
    fun closingWithoutPublishing_deletesEverything() {
        store.begin(request).use { output ->
            output.file.writeText("half a video")
            output.audio.writeText("sound")
        }
        assertTrue(gallery.pending.isEmpty() && gallery.videos.isEmpty())
        assertEquals(emptyList<File>(), work.listFiles().orEmpty().toList())
        assertTrue(running.isEmpty())
    }

    @Test
    fun anEmptyVideo_isNotPublished() {
        store.begin(request).use { output -> assertThrows(IOException::class.java) { output.publish() } }
        assertTrue(gallery.pending.isEmpty() && gallery.videos.isEmpty())
    }

    @Test
    fun leftoversOfACrash_areDeleted_andARunningExportIsNot() {
        val crashed = store(running = HashSet()).begin(request)
        crashed.audio.writeText("old sound")
        val active = store.begin(request)
        active.audio.writeText("sound")
        assertEquals("begin deletes the leftovers", listOf(2L), gallery.unfinished())
        assertFalse(crashed.audio.exists())

        store.deleteLeftovers()
        assertEquals(listOf(2L), gallery.unfinished())
        assertTrue(active.audio.exists() && active.file.exists())
    }

    @Test
    fun cleaningBeforeAnyExport_createsNothing() {
        store.deleteLeftovers()
        assertFalse(work.exists())
    }

    @Test
    fun aFullDisk_isReported_andReservesNothing() {
        gallery.freeBytes = 10_000_000
        val error = assertThrows(NotEnoughSpaceException::class.java) { store.begin(request) }
        assertEquals(gallery.folder, error.folder)
        gallery.freeBytes = Long.MAX_VALUE
        val cacheFull = store(workSpace = 0)
        assertEquals(work, assertThrows(NotEnoughSpaceException::class.java) { cacheFull.begin(request) }.folder)
        assertTrue(gallery.pending.isEmpty() && running.isEmpty())
    }
}
