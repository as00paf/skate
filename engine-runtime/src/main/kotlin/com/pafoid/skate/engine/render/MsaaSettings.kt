package com.pafoid.skate.engine.render

/** The project's graphics settings write it; the renderer gives its frame buffer this many samples every frame. */
object MsaaSettings {
    /** E.g. `-Dskate.msaa=8`. */
    const val SAMPLES_PROPERTY = "skate.msaa"

    @Volatile
    var samples: Int = System.getProperty(SAMPLES_PROPERTY)?.toIntOrNull()?.coerceIn(0, 8)
        ?: 2

    /** Returns the new sample count. */
    fun cycle(): Int {
        val steps = intArrayOf(1, 2, 4, 8)
        val idx = steps.indexOf(samples).let { if (it < 0) 2 else it }
        samples = steps[(idx + 1) % steps.size]
        return samples
    }
}
