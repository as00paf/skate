package com.pafoid.skate.engine.gameplay.interaction

import org.joml.Vector3f

data class FocusCandidate(val position: Vector3f, val radius: Float, val offered: Boolean = true)

/** Among offered candidates within their radius, the one most in front wins; the nearer one breaks a tie. */
object InteractionFocus {
    private const val TIE = 1e-4f

    /** -1 when none. [forward] need not be normalized. */
    fun choose(from: Vector3f, forward: Vector3f, candidates: List<FocusCandidate>): Int {
        val facing = Vector3f(forward).let { if (it.lengthSquared() > 0f) it.normalize() else it }
        val to = Vector3f()
        var best = -1
        var bestDot = 0f
        var bestDistance = 0f
        candidates.forEachIndexed { i, c ->
            if (!c.offered) return@forEachIndexed
            val distance = from.distance(c.position)
            if (distance > c.radius) return@forEachIndexed
            val dot = if (distance < 1e-5f) 1f else c.position.sub(from, to).normalize().dot(facing)
            val better = best < 0 || dot > bestDot + TIE || (dot > bestDot - TIE && distance < bestDistance)
            if (better) {
                best = i
                bestDot = dot
                bestDistance = distance
            }
        }
        return best
    }
}
