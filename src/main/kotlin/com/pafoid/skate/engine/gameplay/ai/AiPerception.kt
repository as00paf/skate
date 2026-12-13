package com.pafoid.skate.engine.gameplay.ai

import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * The view cone is measured round the vertical axis so a target above or below still counts; a ray to the chest, or
 * else the head, must meet nothing but the target.
 */
object AiPerception {

    /** [yaw] radians, 0 = +Z. */
    fun inView(eye: Vector3f, yaw: Float, tuning: AiProfile, point: Vector3f): Boolean {
        if (eye.distance(point) > tuning.sightRange) return false
        val dx = point.x - eye.x
        val dz = point.z - eye.z
        if (dx * dx + dz * dz < 1e-6f) return true
        return abs(angleBetween(yaw, atan2(dx, dz))) <= Math.toRadians(tuning.fieldOfView / 2.0).toFloat()
    }

    /** Children of [target] count as the target; [own] is skipped. */
    fun clear(queries: ScenePhysicsQueries, eye: Vector3f, point: Vector3f, target: GameObject, layers: Int, own: IPhysicsBody3D?): Boolean {
        val hit = queries.raycast(eye, point, layers, own) ?: return true
        return belongsTo(hit.gameObject, target)
    }

    fun sees(
        queries: ScenePhysicsQueries, eye: Vector3f, yaw: Float, tuning: AiProfile,
        target: GameObject, chest: Vector3f, head: Vector3f, own: IPhysicsBody3D?,
    ): Boolean {
        if (!inView(eye, yaw, tuning, chest) && !inView(eye, yaw, tuning, head)) return false
        return clear(queries, eye, chest, target, tuning.sightLayers, own) || clear(queries, eye, head, target, tuning.sightLayers, own)
    }

    fun hears(listener: Vector3f, noise: Vector3f, loudness: Float, tuning: AiProfile): Boolean =
        tuning.hearing && listener.distance(noise) <= loudness * tuning.hearingRange

    /** Radians, -π..π. */
    fun angleBetween(from: Float, to: Float): Float {
        var d = (to - from) % TWO_PI
        if (d > PI) d -= TWO_PI
        if (d < -PI) d += TWO_PI
        return d
    }

    /** Radians, 0 = +Z. */
    fun headingTo(from: Vector3f, to: Vector3f): Float = atan2(to.x - from.x, to.z - from.z)

    /** Degrees, + down, as `PlayerController.aimPitch`. */
    fun pitchTo(from: Vector3f, to: Vector3f): Float {
        val dx = to.x - from.x
        val dz = to.z - from.z
        return Math.toDegrees(atan2((from.y - to.y).toDouble(), sqrt(dx * dx + dz * dz).toDouble())).toFloat()
    }

    private fun belongsTo(go: GameObject?, target: GameObject): Boolean {
        var at = go
        while (at != null) {
            if (at === target) return true
            at = at.parent
        }
        return false
    }

    private const val PI = Math.PI.toFloat()
    private const val TWO_PI = (2 * Math.PI).toFloat()
}
