package com.pafoid.skate.engine.render.state

/**
 * Sort keys that draw blended meshes back to front in a [DrawQueue]: the farthest first, so each one blends over what
 * is behind it. Equal distances keep submission order (the queue's sort is stable).
 */
object TransparentOrder {
    /** Non-negative floats order like their bit patterns, so negating the bits sorts the farthest first. */
    fun key(distanceSquared: Float): Long =
        if (distanceSquared > 0f) -distanceSquared.toRawBits().toLong() else 0L
}
