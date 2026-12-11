package com.pafoid.skate.engine.physics3d

/**
 * Closing speed before the solver ran times the reduced mass `1 / (1/m₁ + 1/m₂)`, so the same drop gives the same value
 * on every backend and damage thresholds don't depend on it.
 */
object ContactImpulse {
    /** [relativeNormalSpeed] below 0 means approaching. 0 when they separate or neither side can move. */
    fun of(relativeNormalSpeed: Float, inverseMass1: Float, inverseMass2: Float): Float {
        val inverseSum = inverseMass1 + inverseMass2
        if (inverseSum <= 0f || relativeNormalSpeed >= 0f) return 0f
        return -relativeNormalSpeed / inverseSum
    }
}
