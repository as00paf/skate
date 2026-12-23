package com.pafoid.skate.android.video

import android.media.MediaCodecList
import com.pafoid.skate.engine.render.video.VideoEncoder
import com.pafoid.skate.engine.render.video.VideoEncoderProvider

class MediaCodecEncoderProvider : VideoEncoderProvider {
    override fun create(): VideoEncoder? = if (canEncode) MediaCodecEncoder() else null

    private val canEncode: Boolean by lazy {
        val types = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { it.isEncoder }.flatMapTo(HashSet()) { it.supportedTypes.map(String::lowercase) }
        VideoTrackEncoder.MIME in types && AudioTrackEncoder.MIME in types
    }
}
