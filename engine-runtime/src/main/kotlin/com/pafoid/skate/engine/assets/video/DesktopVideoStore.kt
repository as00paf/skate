package com.pafoid.skate.engine.assets.video

import java.io.File
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.time.LocalDateTime

/**
 * Keeps videos in a folder named after the game inside [videos]. A video is written there as `<name>.part` and renamed
 * when complete; the sound track goes in [cache]. An existing file is never overwritten.
 */
class DesktopVideoStore(
    private val gameName: String,
    videos: File = userVideosDirectory(),
    cache: File = gameCacheDirectory(gameName),
    private val now: () -> LocalDateTime = LocalDateTime::now,
    private val usableSpace: (File) -> Long = File::getUsableSpace,
) : VideoStore {
    /** The game's folder; created by the first export. */
    val folder: File = File(videos.absoluteFile, gameFolderName(gameName))

    private val work = File(cache.absoluteFile, WORK_FOLDER)
    private val ownNames = videoNamePattern(gameName)

    override fun begin(request: VideoRequest): VideoOutput {
        Files.createDirectories(folder.toPath())
        Files.createDirectories(work.toPath())
        deleteLeftovers()
        checkSpace(folder, request.reservedVideoBytes() + request.audioTrackBytes())
        checkSpace(work, request.audioTrackBytes())
        return numberedNames(videoFileName(gameName, request.scene, request.extension, now())).firstNotNullOf(::reserve)
    }

    override fun deleteLeftovers() {
        val names = namesIn(folder, PART_SUFFIX) + namesIn(work, LOCK_SUFFIX) + namesIn(work, AUDIO_SUFFIX)
        if (names.isEmpty()) return
        Files.createDirectories(work.toPath())
        for (name in names) ExportLock.tryAcquire(lockOf(name))?.use { deleteFiles(name) }
    }

    private fun namesIn(directory: File, suffix: String): Set<String> =
        directory.list().orEmpty().filter { it.endsWith(suffix) }.map { it.removeSuffix(suffix) }
            .filter(ownNames::matches).toSet()

    private fun checkSpace(directory: File, needed: Long) {
        val free = usableSpace(directory)
        if (free < needed) throw NotEnoughSpaceException(directory, needed, free)
    }

    private fun reserve(name: String): VideoOutput? {
        if (File(folder, name).exists()) return null
        return ExportLock.tryAcquire(lockOf(name))?.let { lock ->
            var created = false
            try {
                created = createPart(name)
                if (created) Output(name, lock) else null
            } finally {
                if (!created) lock.close()
            }
        }
    }

    private fun createPart(name: String): Boolean = try {
        Files.createFile(partOf(name).toPath())
        true
    } catch (_: FileAlreadyExistsException) {
        false
    }

    private fun deleteFiles(name: String) {
        partOf(name).delete()
        audioOf(name).delete()
    }

    private fun partOf(name: String) = File(folder, name + PART_SUFFIX)

    private fun audioOf(name: String) = File(work, name + AUDIO_SUFFIX)

    private fun lockOf(name: String) = File(work, name + LOCK_SUFFIX)

    private inner class Output(private val name: String, private val lock: ExportLock) : VideoOutput {
        private var closed = false

        override val file: File = partOf(name)
        override val audio: File = audioOf(name)

        override fun publish(): PublishedVideo {
            check(!closed) { "$name is already published or closed" }
            if (file.length() == 0L) throw IOException("$name was not written")
            val video = numberedNames(name).firstNotNullOf(::renameTo)
            close()
            return PublishedVideo(video.name, video.toURI())
        }

        private fun renameTo(finalName: String): File? {
            val target = File(folder, finalName)
            return try {
                Files.move(file.toPath(), target.toPath())
                target
            } catch (_: FileAlreadyExistsException) {
                null
            }
        }

        override fun close() {
            if (closed) return
            closed = true
            lock.use { deleteFiles(name) }
        }
    }
}

private const val WORK_FOLDER = "VideoExport"
private const val PART_SUFFIX = ".part"
private const val LOCK_SUFFIX = ".lock"
private const val AUDIO_SUFFIX = ".wav"
