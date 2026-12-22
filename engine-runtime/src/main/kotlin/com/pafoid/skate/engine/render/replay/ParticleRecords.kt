package com.pafoid.skate.engine.render.replay

import org.joml.Matrix4f

/** A record without particles that ends its emitter's earlier ones. */
internal const val NO_RUN = Int.MIN_VALUE

private const val WORLD_FLOATS = 12
private const val VALUES = 2 + WORLD_FLOATS + LOOK_FLOATS
private const val WORLD_AT = 2
private const val LOOK_AT = WORLD_AT + WORLD_FLOATS
private const val EMPTY = Long.MIN_VALUE

/** A ring of spawn records (an emitter's particles born in one recorded frame), indexed by frame. */
@Suppress("TooManyFunctions")
internal class ParticleRecords(private val frames: Int, private val capacity: Int) {
    val entity = IntArray(capacity)
    val run = IntArray(capacity)
    val seed = IntArray(capacity)
    val first = IntArray(capacity)
    val count = IntArray(capacity)
    private val values = FloatArray(capacity * VALUES)
    private var next = 0L

    private val owner = LongArray(frames) { EMPTY }
    private val start = LongArray(frames)
    private val length = IntArray(frames)

    val memoryBytes: Long get() = capacity * (5L * Int.SIZE_BYTES + VALUES * 4L) + frames * (8L + 8L + 4L)

    fun begin(frame: Long) {
        val slot = slot(frame)
        owner[slot] = frame
        start[slot] = next
        length[slot] = 0
    }

    /** The new record's index, or -1 when the frame alone fills the ring. */
    fun add(frame: Long): Int {
        val slot = slot(frame)
        if (length[slot] >= capacity) return -1
        length[slot]++
        return (next++ % capacity).toInt()
    }

    fun isIntact(frame: Long): Boolean {
        val slot = slot(frame)
        return owner[slot] == frame && start[slot] >= next - capacity
    }

    /** Record indices of an intact [frame], newest first. */
    inline fun forEachNewestFirst(frame: Long, body: (Int) -> Unit) {
        for (k in lengthOf(frame) - 1 downTo 0) body(indexOf(frame, k))
    }

    fun lengthOf(frame: Long): Int = length[slot(frame)]

    fun indexOf(frame: Long, k: Int): Int = ((start[slot(frame)] + k) % capacity).toInt()

    /** The particles were born [sinceSpawn] seconds before the frame's time, in a game running at [step] a frame. */
    fun setTiming(r: Int, sinceSpawn: Float, step: Float) {
        values[r * VALUES] = sinceSpawn
        values[r * VALUES + 1] = step
    }

    fun sinceSpawn(r: Int): Float = values[r * VALUES]

    fun step(r: Int): Float = values[r * VALUES + 1]

    fun setWorld(r: Int, m: Matrix4f) {
        val at = r * VALUES + WORLD_AT
        for (column in 0..3) for (row in 0..2) values[at + column * 3 + row] = m[column, row]
    }

    fun world(r: Int, out: Matrix4f): Matrix4f {
        val at = r * VALUES + WORLD_AT
        out.identity()
        for (column in 0..3) for (row in 0..2) out[column, row] = values[at + column * 3 + row]
        return out
    }

    val looks: FloatArray get() = values

    fun lookAt(r: Int): Int = r * VALUES + LOOK_AT

    fun clear() {
        next = 0
        owner.fill(EMPTY)
    }

    private fun slot(frame: Long): Int = (frame % frames).toInt()
}
