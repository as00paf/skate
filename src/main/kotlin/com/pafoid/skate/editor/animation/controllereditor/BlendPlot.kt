package com.pafoid.skate.editor.animation.controllereditor

object BlendPlot {
    fun bounds(values: FloatArray): Pair<Float, Float> {
        val lo = values.minOrNull() ?: 0f
        val hi = values.maxOrNull() ?: 0f
        if (hi - lo < 1e-4f) return (lo - 1f) to (hi + 1f)
        val m = (hi - lo) * 0.1f
        return (lo - m) to (hi + m)
    }
}
