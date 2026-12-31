package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.gameplay.STANDARD_GRAVITY
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import org.joml.Vector3f
import kotlin.math.sqrt

/** Follows a body in the air along its fall to the ground it will meet. */
internal class FallProbe(
    private val queries: GroundQueries,
    private val mask: Int,
    private val body: IPhysicsBody3D,
) {
    /** Seconds until [feet], moving at [velocity], are [height] above ground; NaN when they meet none in time. */
    fun seconds(feet: Vector3f, velocity: Vector3f, height: Float): Float {
        var top = feet.y
        for (step in 1..STEPS) {
            val t = step * STEP
            val y = feet.y + velocity.y * t - STANDARD_GRAVITY / 2f * t * t
            if (y >= top) {
                top = y
                continue
            }
            val x = feet.x + velocity.x * t
            val z = feet.z + velocity.z * t
            val hit = queries.raycast(Vector3f(x, top, z), Vector3f(x, y - height, z), mask, body)
            if (hit != null) return fallTo(hit.point.y + height, feet.y, velocity.y).coerceIn(0f, t)
            top = y
        }
        return Float.NaN
    }

    private fun fallTo(y: Float, from: Float, speed: Float): Float =
        (speed + sqrt((speed * speed + 2f * STANDARD_GRAVITY * (from - y)).coerceAtLeast(0f))) / STANDARD_GRAVITY

    private companion object {
        /** Seconds. */
        const val STEP = 0.05f
        const val STEPS = 40
    }
}
