package com.pafoid.skate.engine.gameplay.camera

import org.joml.Vector3f
import kotlin.math.exp
import kotlin.math.sqrt

/** Stands at the spot nearest the target, then follows it from that side within a distance range, at the spot's height. */
object SpotFollow {
    /** -1 when there is none. */
    fun nearest(spots: List<Vector3f>, target: Vector3f): Int {
        var best = -1
        var bestDistance = Float.MAX_VALUE
        spots.forEachIndexed { i, spot ->
            val dx = spot.x - target.x
            val dz = spot.z - target.z
            val d = dx * dx + dz * dz
            if (d < bestDistance) {
                bestDistance = d
                best = i
            }
        }
        return best
    }

    /** A target right on the spot keeps the camera on the spot. */
    fun desired(spot: Vector3f, target: Vector3f, minDistance: Float, maxDistance: Float, out: Vector3f = Vector3f()): Vector3f {
        val dx = spot.x - target.x
        val dz = spot.z - target.z
        val distance = sqrt(dx * dx + dz * dz)
        if (distance < 1e-4f) return out.set(spot)
        val clamped = distance.coerceIn(minDistance, maxOf(minDistance, maxDistance))
        val k = clamped / distance
        return out.set(target.x + dx * k, spot.y, target.z + dz * k)
    }

    /** [sharpness] in 1/s (0: no movement). */
    fun ease(current: Vector3f, goal: Vector3f, sharpness: Float, dt: Float): Vector3f =
        current.lerp(goal, 1f - exp(-sharpness * dt))
}
