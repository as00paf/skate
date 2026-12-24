package com.pafoid.skate.engine.gameplay.weapons

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.physics3d.WorldPose
import org.joml.Quaternionf
import org.joml.Vector3f

/** Where a projectile stuck, kept relative to the object it stuck to. A null [host] is a body without an object. */
class StickyAnchor(private val host: GameObject?, point: Vector3f, normal: Vector3f, val surface: String) {
    private val localPoint = Vector3f(point)
    private val localNormal = Vector3f(normal)

    init {
        host?.let(WorldPose::of)?.let { pose ->
            val inverse = Quaternionf(pose.rotation).conjugate()
            localPoint.sub(pose.position).rotate(inverse)
            localNormal.rotate(inverse)
        }
    }

    /** False once the object is gone: what stuck to it falls. */
    val holds: Boolean get() = host == null || (!host.isDead && host.isEnabled && host.parent != null)

    fun point(): Vector3f =
        host?.let(WorldPose::of)?.let { Vector3f(localPoint).rotate(it.rotation).add(it.position) }
            ?: Vector3f(localPoint)

    fun normal(): Vector3f =
        host?.let(WorldPose::of)?.let { Vector3f(localNormal).rotate(it.rotation) } ?: Vector3f(localNormal)
}
