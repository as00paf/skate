package com.pafoid.skate.engine.animation.cloth

import com.pafoid.skate.engine.animation.retarget.JointRemap

/** Collects weighted bones and keeps the [JointRemap.SLOTS] heaviest, scaled to sum to 1. */
internal class Influences(capacity: Int) {
    private val ids = IntArray(capacity)
    private val values = FloatArray(capacity)
    private var count = 0

    fun clear() {
        count = 0
    }

    fun add(id: Int, weight: Float) {
        if (weight <= 0f) return
        ids[count] = id
        values[count++] = weight
    }

    /** Heaviest first at [offset]; unused slots get bone 0 with weight 0. False when nothing was added. */
    fun write(joints: IntArray, weights: FloatArray, offset: Int): Boolean {
        val kept = minOf(count, JointRemap.SLOTS)
        var sum = 0f
        for (slot in 0 until kept) {
            var best = slot
            for (k in slot + 1 until count) if (values[k] > values[best]) best = k
            swap(slot, best)
            sum += values[slot]
        }
        for (slot in 0 until JointRemap.SLOTS) {
            joints[offset + slot] = if (slot < kept) ids[slot] else 0
            weights[offset + slot] = if (slot < kept) values[slot] / sum else 0f
        }
        return kept > 0
    }

    private fun swap(a: Int, b: Int) {
        val id = ids[a]
        val value = values[a]
        ids[a] = ids[b]
        values[a] = values[b]
        ids[b] = id
        values[b] = value
    }
}
