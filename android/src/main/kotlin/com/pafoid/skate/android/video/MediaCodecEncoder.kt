package com.pafoid.skate.android.video

import android.media.MediaFormat
import com.pafoid.skate.engine.render.video.VideoEncoder
import com.pafoid.skate.engine.render.video.VideoSpec
import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer

class MediaCodecEncoder : VideoEncoder {
    private class Session(val spec: VideoSpec) : Closeable {
        private val opened = ArrayDeque<Closeable>()
        private val gate: TrackGate<MediaFormat>
        private val video: VideoTrackEncoder
        private val audio: AudioTrackEncoder?
        private var frames = 0L

        init {
            var ready = false
            try {
                val sink = Mp4Sink(spec.file).also(opened::addFirst)
                gate = TrackGate(if (spec.audio == null) 1 else 2, sink)
                audio = spec.audio?.let { wav -> AudioTrackEncoder(wav, spec, gate, AUDIO).also(opened::addFirst) }
                video = VideoTrackEncoder(spec, gate, VIDEO).also(opened::addFirst)
                ready = true
            } finally {
                if (!ready) close()
            }
        }

        fun write(rgba: ByteBuffer) {
            video.encodeFrame(frames, rgba)
            audio?.encodeFrame(frames)
            frames++
        }

        fun finish() {
            audio?.finish()
            video.finish()
            gate.finish()
        }

        override fun close() {
            var failure: Throwable? = null
            while (opened.isNotEmpty()) {
                runCatching { opened.removeFirst().close() }.onFailure { failure = failure ?: it }
            }
            failure?.let { throw it }
        }
    }

    private var session: Session? = null

    override val fileExtension: String get() = "mp4"

    override fun open(spec: VideoSpec) {
        check(session == null) { "The encoder is already writing ${session?.spec?.file}" }
        try {
            session = encoding { Session(spec) }
        } finally {
            if (session == null) spec.file.delete()
        }
    }

    override fun writeFrame(frame: ByteBuffer) {
        val writing = current()
        encoding { writing.write(frame) }
    }

    override fun finish() {
        val writing = current()
        encoding {
            writing.finish()
            writing.close()
        }
        session = null
    }

    override fun cancel() {
        val writing = session ?: return
        session = null
        try {
            runCatching(writing::close)
        } finally {
            writing.spec.file.delete()
        }
    }

    private fun current() = checkNotNull(session) { "The encoder is not open" }

    private inline fun <T> encoding(work: () -> T): T = try {
        work()
    } catch (e: IllegalStateException) {
        throw IOException("The video could not be encoded: ${e.message}", e)
    }

    private companion object {
        const val VIDEO = 0
        const val AUDIO = 1
    }
}
