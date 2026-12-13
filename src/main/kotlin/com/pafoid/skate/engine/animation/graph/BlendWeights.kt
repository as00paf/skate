package com.pafoid.skate.engine.animation.graph

/** Shared by the runtime trees and the Animator window's preview, so the editor shows exactly the mix played. */
object BlendWeights {
    /** [thresholds] need not be sorted. Outside the range the nearest end child has all the weight. */
    fun blend1D(thresholds: FloatArray, value: Float): FloatArray {
        require(thresholds.isNotEmpty()) { "A 1D blend needs at least one threshold" }
        val order = thresholds.indices.sortedBy { thresholds[it] } // stable, like the runtime sort
        val w = FloatArray(thresholds.size)
        val (lo, hi, upper) = select1D(order.map { thresholds[it] }, value)
        w[order[lo]] += 1f - upper
        w[order[hi]] += upper
        return w
    }

    /** [sorted] ascending: (lower index, upper index, weight of the upper one). */
    internal fun select1D(sorted: List<Float>, value: Float): Triple<Int, Int, Float> {
        if (sorted.size == 1 || value <= sorted.first()) return Triple(0, 0, 0f)
        if (value >= sorted.last()) return Triple(sorted.size - 1, sorted.size - 1, 0f)
        val hi = sorted.indexOfFirst { it >= value }
        val lo = hi - 1
        val span = sorted[hi] - sorted[lo]
        return Triple(lo, hi, if (span <= 0f) 0f else (value - sorted[lo]) / span)
    }

    /** Normalized inverse-square-distance weights; a child exactly there takes all. */
    fun blend2D(xs: FloatArray, ys: FloatArray, x: Float, y: Float): FloatArray {
        require(xs.isNotEmpty() && xs.size == ys.size) { "A 2D blend needs matching positions" }
        val w = FloatArray(xs.size)
        for (i in xs.indices) {
            val d = (xs[i] - x) * (xs[i] - x) + (ys[i] - y) * (ys[i] - y)
            if (d < 1e-8f) { w.fill(0f); w[i] = 1f; return w }
            w[i] = 1f / d
        }
        val sum = w.sum()
        for (i in w.indices) w[i] /= sum
        return w
    }

    /** Null for a clip. */
    fun of(def: MotionDef, x: Float, y: Float = 0f): FloatArray? = when (def) {
        is ClipRef -> null
        is Blend1DDef -> blend1D(FloatArray(def.children.size) { def.children[it].threshold }, x)
        is Blend2DDef -> blend2D(FloatArray(def.children.size) { def.children[it].x }, FloatArray(def.children.size) { def.children[it].y }, x, y)
    }
}
