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
 * else the head, must meet nothing but the target and the viewer's allies.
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

    /** How a viewer sees its target. */
    enum class Sight { HIDDEN, PAST_ALLIES, CLEAR }

    /** [yaw] as in [inView]. Its [body] is skipped, and the allies of [self] do not hide a target. */
    class Viewer(
        val eye: Vector3f,
        val yaw: Float,
        val tuning: AiProfile,
        val body: IPhysicsBody3D? = null,
        val self: GameObject? = null,
    )

    /** The better of the rays to the [chest] and the [head]. Children of [target] count as the target. */
    fun sight(queries: ScenePhysicsQueries, viewer: Viewer, target: GameObject, chest: Vector3f, head: Vector3f): Sight {
        val points = listOf(chest, head)
        if (points.none { inView(viewer.eye, viewer.yaw, viewer.tuning, it) }) return Sight.HIDDEN
        val toChest = along(queries, viewer, chest, target)
        return if (toChest == Sight.CLEAR) toChest else maxOf(toChest, along(queries, viewer, head, target))
    }

    private fun along(queries: ScenePhysicsQueries, viewer: Viewer, point: Vector3f, target: GameObject): Sight {
        val layers = viewer.tuning.sightLayers
        val first = queries.raycast(viewer.eye, point, layers, viewer.body)
        if (first == null || belongsTo(first.gameObject, target)) return Sight.CLEAR
        val hidden = !isAlly(first.gameObject, viewer.self) ||
            queries.raycastAll(viewer.eye, point, layers, viewer.body)
                .firstOrNull { !isAlly(it.gameObject, viewer.self) }
                ?.let { !belongsTo(it.gameObject, target) } == true
        return if (hidden) Sight.HIDDEN else Sight.PAST_ALLIES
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

    private fun isAlly(go: GameObject?, viewer: GameObject?): Boolean =
        viewer != null && generateSequence(go) { it.parent }.any { Factions.allied(viewer, it) }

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
