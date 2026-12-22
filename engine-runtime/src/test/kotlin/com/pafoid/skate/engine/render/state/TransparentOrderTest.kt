package com.pafoid.skate.engine.render.state

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TransparentOrderTest {
    @Test
    fun TransparentOrder_SortsTheFarthestFirst_EqualDistancesInSubmissionOrder() {
        val queue = DrawQueue<String>()
        val submitted = listOf(
            "near" to 1f, "far" to 400f, "zero" to 0f, "middle" to 25f, "middle too" to 25f, "very far" to 1e9f,
        )
        for ((name, d) in submitted) queue.add(TransparentOrder.key(d), name)
        queue.sort()
        val drawn = (0 until queue.size).map(queue::itemAt)
        assertEquals(listOf("very far", "far", "middle", "middle too", "near", "zero"), drawn)
    }

    @Test
    fun TransparentOrder_NegativeOrNegativeZero_CountsAsZero() {
        assertEquals(TransparentOrder.key(0f), TransparentOrder.key(-0f))
        assertEquals(TransparentOrder.key(0f), TransparentOrder.key(-3f))
    }
}
