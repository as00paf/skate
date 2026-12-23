package com.pafoid.skate.engine.assets.video

import kotlin.math.ceil

/** Bytes to have free for the video itself: its estimated size and half as much again. */
fun VideoRequest.reservedVideoBytes(): Long = ceil(estimatedBytes * SAFETY_FACTOR).toLong()

/** Bytes of the temporary 48 kHz stereo 16-bit sound track. */
fun VideoRequest.audioTrackBytes(): Long = ceil(frames.toDouble() / preset.fps * PCM_BYTES_PER_SECOND).toLong()

private const val SAFETY_FACTOR = 1.5
private const val PCM_BYTES_PER_SECOND = 48_000 * 2 * 2
