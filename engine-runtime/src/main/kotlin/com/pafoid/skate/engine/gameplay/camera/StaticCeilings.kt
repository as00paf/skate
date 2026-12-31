package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import org.joml.Vector3f

/**
 * The scenery over a followed object: only fixed surfaces that face down count, so a steep ramp beside the feet or a
 * board carried at the hip is no ceiling. A sphere that slips up past a ceiling's edge is still held at the height that
 * fits under its underside. A bar ([CameraBars.isThin]) is no ceiling.
 */
class StaticCeilings(private val queries: GroundQueries) {

    /** The fraction of [SphereProbe.ceiling]. */
    fun cast(from: Vector3f, to: Vector3f, radius: Float, exclude: IPhysicsBody3D?): Float? =
        ceiling(from, to, radius, exclude)?.fraction

    /** As [cast], for monkey bars alone. */
    fun monkeyBars(from: Vector3f, to: Vector3f, radius: Float, exclude: IPhysicsBody3D?): Float? =
        ceiling(from, to, radius, exclude)?.takeIf { it.go?.let(CameraBars::isMonkeyBars) == true }?.fraction

    private class Ceiling(val go: GameObject?, val fraction: Float)

    private fun ceiling(from: Vector3f, to: Vector3f, radius: Float, exclude: IPhysicsBody3D?): Ceiling? =
        queries.sphereCast(radius, from, to, ALL_LAYERS, exclude)?.takeIf(::isCeiling)
            ?.let { Ceiling(it.gameObject, it.fraction - radius * (1f + it.normal.y) / (to.y - from.y)) }

    private fun isCeiling(hit: PhysicsHit): Boolean {
        val body = hit.gameObject?.getComponent<RigidBody3D>()
        val fixed = hit.part == null && (body == null || body.bodyType == BodyType.Static)
        val thin = hit.gameObject?.let(CameraBars::isThin) == true
        return fixed && !thin && hit.fraction > 0f && hit.normal.y <= MAX_CEILING_NORMAL_Y
    }

    private companion object {
        const val MAX_CEILING_NORMAL_Y = -0.5f
    }
}
