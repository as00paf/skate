package com.pafoid.skate.engine.render

/**
 * The editor writes it; [FrameBuffer] reads it at creation time, so the frame buffer must be recreated when it changes.
 */
object MsaaSettings {
    /** E.g. `-Dskate.msaa=8`. */
    const val SAMPLES_PROPERTY = "skate.msaa"

    @Volatile
    var samples: Int = System.getProperty(SAMPLES_PROPERTY)?.toIntOrNull()?.coerceIn(0, 8)
        ?: 4

    /** Returns the new sample count. */
    fun cycle(): Int {
        val steps = intArrayOf(1, 2, 4, 8)
        val idx = steps.indexOf(samples).let { if (it < 0) 2 else it }
        samples = steps[(idx + 1) % steps.size]
        return samples
    }
}
