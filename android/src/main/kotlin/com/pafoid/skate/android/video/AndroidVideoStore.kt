package com.pafoid.skate.android.video

import com.pafoid.skate.engine.assets.video.NotEnoughSpaceException
import com.pafoid.skate.engine.assets.video.PublishedVideo
import com.pafoid.skate.engine.assets.video.VideoOutput
import com.pafoid.skate.engine.assets.video.VideoRequest
import com.pafoid.skate.engine.assets.video.VideoStore
import com.pafoid.skate.engine.assets.video.audioTrackBytes
import com.pafoid.skate.engine.assets.video.reservedVideoBytes
import com.pafoid.skate.engine.assets.video.videoFileName
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.time.LocalDateTime

internal class AndroidVideoStore(
    private val gameName: String,
    private val gallery: VideoGallery,
    private val work: File,
    private val now: () -> LocalDateTime = LocalDateTime::now,
    private val running: MutableSet<Long> = runningExports,
    private val usableSpace: (File) -> Long = File::getUsableSpace,
) : VideoStore {
    override fun begin(request: VideoRequest): VideoOutput {
        Files.createDirectories(work.toPath())
        deleteLeftovers()
        val audioBytes = request.audioTrackBytes()
        checkSpace(gallery.folder, request.reservedVideoBytes() + audioBytes, gallery.freeBytes)
        checkSpace(work, audioBytes, usableSpace(work))
        val name = videoFileName(gameName, request.scene, request.extension, now())
        return synchronized(running) { Output(gallery.reserve(name)).also { running += it.id } }
    }

    override fun deleteLeftovers() = synchronized(running) {
        gallery.unfinished().filterNot(running::contains).forEach(gallery::delete)
        work.listFiles().orEmpty()
            .filter { it.name.endsWith(AUDIO_SUFFIX) && it.name.removeSuffix(AUDIO_SUFFIX).toLongOrNull() !in running }
            .forEach { it.delete() }
    }

    private fun checkSpace(directory: File, needed: Long, free: Long) {
        if (free < needed) throw NotEnoughSpaceException(directory, needed, free)
    }

    private inner class Output(private val entry: VideoGallery.Entry) : VideoOutput {
        val id = entry.id
        private var closed = false
        private var published = false

        override val file: File = entry.file
        override val audio: File = File(work, "$id$AUDIO_SUFFIX")

        override fun publish(): PublishedVideo {
            check(!closed) { "${file.name} is already published or closed" }
            if (file.length() == 0L) throw IOException("${file.name} was not written")
            val name = gallery.publish(id)
            published = true
            close()
            return PublishedVideo(name, entry.uri)
        }

        override fun close() {
            if (closed) return
            closed = true
            try {
                audio.delete()
                if (!published) gallery.delete(id)
            } finally {
                synchronized(running) { running -= id }
            }
        }
    }

    private companion object {
        const val AUDIO_SUFFIX = ".wav"
        val runningExports = HashSet<Long>()
    }
}
