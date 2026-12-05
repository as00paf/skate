package com.pafoid.skate.engine.physics3d

/** Range of constraint solver iterations per step (PHY-40), shared by the backends, the factory and the editor. */
object SolverIterations {
    /** Bullet's and Jolt's own default. */
    const val DEFAULT = 10
    const val MIN = 1
    const val MAX = 100

    fun clamp(iterations: Int): Int = iterations.coerceIn(MIN, MAX)
}
