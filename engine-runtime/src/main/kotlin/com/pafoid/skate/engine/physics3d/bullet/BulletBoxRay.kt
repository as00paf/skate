package com.pafoid.skate.engine.physics3d.bullet

import com.jme3.bullet.collision.PhysicsCollisionObject
import com.jme3.bullet.collision.shapes.BoxCollisionShape
import com.jme3.math.Quaternion
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs

/**
 * Bullet's ray cast stops up to a few centimetres short of a convex shape, by an amount that changes from ray to ray:
 * enough to shake a car on its suspension. This finds where a ray that hit a box really enters it.
 */
internal class BulletBoxRay {
    /** World-space normal of the face the last [enter] went through. */
    val normal = Vector3f()

    private val jme = JmeVector3f()
    private val jmeRotation = Quaternion()
    private val rotation = Quaternionf()
    private val center = Vector3f()
    private val half = Vector3f()
    private val start = Vector3f()
    private val delta = Vector3f()

    /** Fraction of [from]..[to] at which the ray enters [body]; null if it is not a lone box or is not entered. */
    fun enter(body: PhysicsCollisionObject, from: Vector3f, to: Vector3f): Float? {
        val box = body.collisionShape as? BoxCollisionShape ?: return null
        box.getHalfExtents(jme)
        half.set(jme.x, jme.y, jme.z)
        box.getScale(jme)
        half.mul(jme.x, jme.y, jme.z)
        body.getPhysicsLocation(jme)
        center.set(jme.x, jme.y, jme.z)
        body.getPhysicsRotation(jmeRotation)
        rotation.set(jmeRotation.x, jmeRotation.y, jmeRotation.z, jmeRotation.w)
        rotation.transformInverse(from.sub(center, start))
        rotation.transformInverse(to.sub(from, delta))
        return slabs()?.also { rotation.transform(normal) }
    }

    private fun slabs(): Float? {
        var enter = Float.NEGATIVE_INFINITY
        var leave = Float.POSITIVE_INFINITY
        for (axis in 0..2) {
            val s = start[axis]
            val d = delta[axis]
            val h = half[axis]
            if (d == 0f) {
                if (abs(s) > h) return null
                continue
            }
            val side = if (d > 0f) -1f else 1f
            val near = (side * h - s) / d
            if (near > enter) {
                enter = near
                normal.zero().setComponent(axis, side)
            }
            leave = minOf(leave, (-side * h - s) / d)
        }
        return enter.takeIf { it in 0f..1f && it <= leave }
    }
}
