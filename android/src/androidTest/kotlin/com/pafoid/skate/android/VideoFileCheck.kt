package com.pafoid.skate.android

import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.android.audio.MediaCodecPcmStream
import com.pafoid.skate.engine.assets.video.PublishedVideo
import java.io.File
import java.io.IOException
import kotlin.math.abs

class VideoFileCheck(video: PublishedVideo) {
    class Track(val format: MediaFormat, val timesUs: List<Long>) {
        val mime: String = format.getString(MediaFormat.KEY_MIME).orEmpty()
    }

    private val file = download(video)
    private val tracks: List<Track> = readTracks()

    val video: Track = tracks.first { it.mime.startsWith("video/") }
    val audio: Track? = tracks.firstOrNull { it.mime.startsWith("audio/") }
    val bytes: Long = file.length()

    fun frame(index: Int): Bitmap {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            return checkNotNull(retriever.getFrameAtIndex(index)) { "frame $index of ${file.name} does not decode" }
        } finally {
            retriever.release()
        }
    }

    class Sound(val peak: Int, val seconds: Double, val startsAt: Double)

    fun sound(): Sound = MediaCodecPcmStream(file.path, mono = true).use { stream ->
        val buffer = ShortArray(4096)
        val levels = ArrayList<Int>()
        while (true) {
            val count = stream.read(buffer)
            if (count == 0) break
            for (i in 0 until count) levels += abs(buffer[i].toInt())
        }
        val rate = stream.sampleRate.toDouble()
        Sound(levels.max(), levels.size / rate, levels.indexOfFirst { it > HEARD } / rate)
    }

    private fun readTracks(): List<Track> {
        val probe = MediaExtractor()
        try {
            probe.setDataSource(file.path)
            return (0 until probe.trackCount).map { index ->
                probe.selectTrack(index)
                val times = ArrayList<Long>()
                while (probe.sampleTime >= 0) {
                    times += probe.sampleTime
                    probe.advance()
                }
                probe.unselectTrack(index)
                probe.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                Track(probe.getTrackFormat(index), times)
            }
        } finally {
            probe.release()
        }
    }

    private companion object {
        const val HEARD = 2_000

        fun download(video: PublishedVideo): File {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val pulled = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let(::File)
            val folder = (pulled ?: context.cacheDir).apply { mkdirs() }
            val copy = File(folder, video.name)
            val input = context.contentResolver.openInputStream(Uri.parse(video.uri.toString()))
                ?: throw IOException("${video.uri} does not open")
            input.use { from -> copy.outputStream().use(from::copyTo) }
            Log.i(PlayerActivity.TAG, "[video-export] ${video.name}: ${copy.length()} B, copied to $copy")
            return copy
        }
    }
}
