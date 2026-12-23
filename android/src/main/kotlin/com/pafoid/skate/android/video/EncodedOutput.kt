package com.pafoid.skate.android.video

import android.media.MediaCodec
import java.nio.ByteBuffer

internal val MediaCodec.BufferInfo.isLast: Boolean get() = flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0

internal fun MediaCodec.encodedSample(index: Int, info: MediaCodec.BufferInfo): ByteBuffer? {
    if (info.size == 0 || info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) return null
    val data = checkNotNull(getOutputBuffer(index)) { "no output buffer $index" }
    data.limit(info.offset + info.size).position(info.offset)
    return data
}
