package com.pafoid.skate.android.video

import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.Closeable
import java.io.File
import java.nio.ByteBuffer

internal class Mp4Sink(file: File) : TrackSink<MediaFormat>, Closeable {
    private val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private val info = MediaCodec.BufferInfo()

    override fun addTrack(format: MediaFormat): Int = muxer.addTrack(format)

    override fun start() = muxer.start()

    override fun write(track: Int, data: ByteBuffer, timeUs: Long, keyFrame: Boolean) {
        info.set(data.position(), data.remaining(), timeUs, if (keyFrame) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
        muxer.writeSampleData(track, data, info)
    }

    override fun stop() = muxer.stop()

    override fun close() = muxer.release()
}
