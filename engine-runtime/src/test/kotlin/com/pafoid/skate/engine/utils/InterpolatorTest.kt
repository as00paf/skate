package com.pafoid.skate.engine.utils

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class InterpolatorTest {

    @Test
    fun Interpolator_CubicSplineHitsTheKeysAndFollowsTheTangents() {
        assertEquals(0f, Interpolator.cubicSpline(0f, 1f, 1f, 1f, 0f, 1f))
        assertEquals(1f, Interpolator.cubicSpline(0f, 1f, 1f, 1f, 1f, 1f))
        assertEquals(0.5f, Interpolator.cubicSpline(0f, 1f, 1f, 1f, 0.5f, 1f), 1e-6f)
    }

    @Test
    fun Interpolator_CubicSplineScalesTangentsByTheKeyframeGap() {
        assertEquals(0.25f, Interpolator.cubicSpline(0f, 1f, 0f, 0f, 0.5f, 2f), 1e-6f)
    }
}
