package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Vector3f

/** What is around the feet: the free height above, the width of the ground across the heading. Metres. */
object Surroundings {

    /** NaN when nothing is within [reach] above the feet. */
    fun overhead(feet: Vector3f, reach: Float, queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?): Float {
        val hit = queries.raycast(Vector3f(feet).add(0f, START, 0f), Vector3f(feet).add(0f, reach, 0f), layerMask, exclude) ?: return Float.NaN
        return hit.point.y - feet.y
    }

    /**
     * The ground's width across [heading] through the feet, probed every [STEP] out to half of [maxWidth] each side.
     * NaN when it is wider than that, or when there is no ground under the feet.
     */
    fun groundWidth(
        feet: Vector3f, heading: Vector3f, maxWidth: Float, queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?,
    ): Float {
        val side = Vector3f(heading.z, 0f, -heading.x)
        if (side.lengthSquared() < 1e-8f || maxWidth <= 0f) return Float.NaN
        side.normalize()
        if (!groundAt(feet, side, 0f, queries, layerMask, exclude)) return Float.NaN
        val half = maxWidth / 2f
        val right = edge(feet, side, half, queries, layerMask, exclude) ?: return Float.NaN
        val left = edge(feet, Vector3f(side).negate(), half, queries, layerMask, exclude) ?: return Float.NaN
        return right + left
    }

    private fun edge(feet: Vector3f, dir: Vector3f, half: Float, queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?): Float? {
        var d = STEP
        while (d <= half + 1e-4f) {
            if (!groundAt(feet, dir, d, queries, layerMask, exclude)) return d - STEP / 2f
            d += STEP
        }
        return null
    }

    private fun groundAt(feet: Vector3f, dir: Vector3f, offset: Float, queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?): Boolean {
        val at = Vector3f(feet).fma(offset, dir)
        val hit = queries.raycast(Vector3f(at).add(0f, START, 0f), Vector3f(at).sub(0f, DROP, 0f), layerMask, exclude) ?: return false
        return hit.normal.y >= MIN_GROUND_UP
    }

    /** Above the ground under the feet, below a low ceiling. */
    private const val START = 0.1f

    /** Deeper than this beside the feet is off the beam. */
    private const val DROP = 0.3f
    const val STEP = 0.05f
    private const val MIN_GROUND_UP = 0.7f
}
