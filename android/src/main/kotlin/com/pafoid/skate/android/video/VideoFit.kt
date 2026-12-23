package com.pafoid.skate.android.video

import java.io.IOException

internal fun fitVideo(wanted: PixelSize, alignment: PixelSize, supported: (PixelSize) -> Boolean): PixelSize =
    SCALES.asSequence().map { (part, whole) -> wanted.scaled(part, whole, alignment) }
        .filter { it.width > 0 && it.height > 0 }
        .firstOrNull(supported)
        ?: throw IOException("This device cannot encode a ${wanted.width} x ${wanted.height} video")

private fun PixelSize.scaled(part: Int, whole: Int, alignment: PixelSize) =
    PixelSize(aligned(width * part / whole, alignment.width), aligned(height * part / whole, alignment.height))

private fun aligned(length: Int, step: Int): Int {
    val even = if (step % 2 == 0) step else step * 2
    return length / even * even
}

private val SCALES = listOf(1 to 1, 3 to 4, 2 to 3, 1 to 2, 1 to 3, 1 to 4)
