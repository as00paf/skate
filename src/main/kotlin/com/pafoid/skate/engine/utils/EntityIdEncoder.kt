package com.pafoid.skate.engine.utils

import kotlin.math.round

/** IDs are shifted by one on the GPU because 0 means "nothing hit" in picking. */
object EntityIdEncoder {
    private const val OFFSET = 1f

    fun encode(id: Int): Float = id.toFloat() + OFFSET

    /** Rounds: the value read back may carry float error. */
    fun decode(encodedId: Float): Int = round((encodedId - OFFSET)).toInt()

    const val NO_ENTITY: Float = 0f
}
