package com.pafoid.skate.engine.gameplay.traversal

import org.joml.Vector3f

/** What is around the feet: the free height above, the width of the ground across the heading. Metres. */
object Surroundings {

    /** NaN when nothing is within [reach] above the feet. */
    fun overhead(feet: Vector3f, reach: Float, probe: Probe): Float {
        val hit = probe.ray(Vector3f(feet).add(0f, START, 0f), Vector3f(feet).add(0f, reach, 0f))
        return if (hit == null) Float.NaN else hit.point.y - feet.y
    }

    /**
     * The ground's width across [heading] through the feet, probed every [STEP] out to half of [maxWidth] each side.
     * NaN when it is wider than that, when there is no ground under the feet, or when the ground just behind them is
     * not narrow too: at an edge and at the seam of two steps the rays beside the feet miss for a frame.
     */
    fun groundWidth(feet: Vector3f, heading: Vector3f, maxWidth: Float, probe: Probe): Float {
        val side = Vector3f(heading.z, 0f, -heading.x)
        if (side.lengthSquared() < 1e-8f || maxWidth <= 0f) return Float.NaN
        side.normalize()
        val here = widthAt(feet, side, maxWidth, probe)
        val behind = Vector3f(feet).fma(-BEHIND, Vector3f(-side.z, 0f, side.x))
        return if (here.isNaN() || widthAt(behind, side, maxWidth, probe).isNaN()) Float.NaN else here
    }

    private fun widthAt(feet: Vector3f, side: Vector3f, maxWidth: Float, probe: Probe): Float {
        if (!groundAt(feet, side, 0f, probe)) return Float.NaN
        val right = edge(feet, side, maxWidth / 2f, probe)
        val left = edge(feet, Vector3f(side).negate(), maxWidth / 2f, probe)
        return if (right == null || left == null) Float.NaN else right + left
    }

    private fun edge(feet: Vector3f, dir: Vector3f, half: Float, probe: Probe): Float? {
        var d = STEP
        while (d <= half + 1e-4f && groundAt(feet, dir, d, probe)) d += STEP
        return if (d <= half + 1e-4f) d - STEP / 2f else null
    }

    private fun groundAt(feet: Vector3f, dir: Vector3f, offset: Float, probe: Probe): Boolean {
        val at = Vector3f(feet).fma(offset, dir)
        val hit = probe.ray(Vector3f(at).add(0f, START, 0f), Vector3f(at).sub(0f, DROP, 0f))
        return hit != null && hit.normal.y >= MIN_GROUND_UP
    }

    /** Above the ground under the feet, below a low ceiling. */
    private const val START = 0.1f

    /** Deeper than this beside the feet is off the beam. */
    private const val DROP = 0.3f
    const val STEP = 0.05f
    private const val BEHIND = 0.1f
    private const val MIN_GROUND_UP = 0.7f
}
