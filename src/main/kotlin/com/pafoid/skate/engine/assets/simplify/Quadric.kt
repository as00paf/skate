package com.pafoid.skate.engine.assets.simplify

/** Symmetric 4x4 error quadric (Garland and Heckbert): the sum of squared distances to a set of weighted planes. */
internal class Quadric {
    private val m = DoubleArray(10)

    fun addPlane(a: Double, b: Double, c: Double, d: Double, weight: Double) {
        m[0] += weight * a * a; m[1] += weight * a * b; m[2] += weight * a * c; m[3] += weight * a * d
        m[4] += weight * b * b; m[5] += weight * b * c; m[6] += weight * b * d
        m[7] += weight * c * c; m[8] += weight * c * d
        m[9] += weight * d * d
    }

    fun add(other: Quadric) {
        for (i in m.indices) m[i] += other.m[i]
    }

    fun error(x: Double, y: Double, z: Double): Double {
        val e = m[0] * x * x + 2 * m[1] * x * y + 2 * m[2] * x * z + 2 * m[3] * x +
            m[4] * y * y + 2 * m[5] * y * z + 2 * m[6] * y +
            m[7] * z * z + 2 * m[8] * z + m[9]
        return if (e > 0.0) e else 0.0
    }

    fun errorSum(other: Quadric, x: Double, y: Double, z: Double): Double = error(x, y, z) + other.error(x, y, z)
}
