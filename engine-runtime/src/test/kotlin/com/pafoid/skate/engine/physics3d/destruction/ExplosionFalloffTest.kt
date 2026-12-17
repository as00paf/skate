package com.pafoid.skate.engine.physics3d.destruction

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ExplosionFalloffTest {
    @Test
    fun Falloff_IsFullAtTheCentreAndZeroAtTheRadius() {
        assertEquals(1f, explosionFalloff(0f, 4f))
        assertEquals(0.75f, explosionFalloff(1f, 4f), 1e-6f)
        assertEquals(0f, explosionFalloff(4f, 4f))
        assertEquals(0f, explosionFalloff(9f, 4f))
    }

    @Test
    fun Falloff_BadInputs_GiveNothing() {
        assertEquals(0f, explosionFalloff(1f, 0f))
        assertEquals(0f, explosionFalloff(Float.NaN, 4f))
        assertEquals(0f, explosionFalloff(Float.POSITIVE_INFINITY, 4f))
    }
}
