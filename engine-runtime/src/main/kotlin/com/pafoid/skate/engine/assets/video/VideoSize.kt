package com.pafoid.skate.engine.assets.video

import kotlin.math.ceil

/** Bytes to have free for the video itself: its estimated size and half as much again. */
fun VideoRequest.reservedVideoBytes(): Long = ceil(estimatedVideoBytes() * SAFETY_FACTOR).toLong()

/** Bytes of the temporary 48 kHz stereo 16-bit sound track. */
fun VideoRequest.audioTrackBytes(): Long = ceil(seconds * PCM_BYTES_PER_SECOND).toLong()

private val VideoRequest.seconds: Double get() = frames.toDouble() / preset.fps

private fun VideoRequest.estimatedVideoBytes(): Double =
    if (extension == MOTION_JPEG_EXTENSION) {
        frames * (preset.width.toDouble() * preset.height * MOTION_JPEG_BYTES_PER_PIXEL) + audioTrackBytes()
    } else {
        seconds * (preset.videoBitsPerSecond + preset.audioBitsPerSecond) / Byte.SIZE_BITS
    }

private const val SAFETY_FACTOR = 1.5
private const val PCM_BYTES_PER_SECOND = 48_000 * 2 * 2
private const val MOTION_JPEG_EXTENSION = "avi"
private const val MOTION_JPEG_BYTES_PER_PIXEL = 0.04
