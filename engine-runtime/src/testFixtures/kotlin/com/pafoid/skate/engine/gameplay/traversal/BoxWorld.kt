package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs

/** Static axis-aligned boxes answering rays, box overlaps and casts of upright capsules, which count as boxes. */
internal class BoxWorld : ScenePhysicsQueries {
    class Box(val go: GameObject, val min: Vector3f, val max: Vector3f)

    val boxes = ArrayList<Box>()

    fun box(name: String, min: Vector3f, max: Vector3f) = GameObject(name).also { boxes += Box(it, min, max) }

    fun add(go: GameObject, center: Vector3f, half: Vector3f) {
        boxes += Box(go, Vector3f(center).sub(half), Vector3f(center).add(half))
    }

    override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? {
        val d = Vector3f(to).sub(from)
        return boxes.mapNotNull { slab(from, d, it) }.minByOrNull { it.fraction }
    }

    override fun raycastAll(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?) =
        listOfNotNull(raycast(from, to, layerMask, excludeBody))

    override fun shapeCast(shape: ColliderShape, from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? {
        val capsule = shape as ColliderShape.Capsule
        val size = Vector3f(capsule.radius, capsule.height / 2f + capsule.radius, capsule.radius)
        val d = Vector3f(to).sub(from)
        return boxes.map { Box(it.go, Vector3f(it.min).sub(size), Vector3f(it.max).add(size)) }
            .mapNotNull { slab(from, d, it) }.minByOrNull { it.fraction }
    }

    override fun overlap(shape: ColliderShape, position: Vector3f, rotation: Quaternionf, layerMask: Int, excludeBody: IPhysicsBody3D?): List<GameObject> {
        val h = (shape as ColliderShape.Box).halfExtents
        val ext = Vector3f()
        for (axis in 0..2) {
            val v = Vector3f(if (axis == 0) h.x else 0f, if (axis == 1) h.y else 0f, if (axis == 2) h.z else 0f).rotate(rotation)
            ext.add(abs(v.x), abs(v.y), abs(v.z))
        }
        val min = Vector3f(position).sub(ext)
        val max = Vector3f(position).add(ext)
        return boxes.filter { b ->
            b.min.x < max.x && b.max.x > min.x && b.min.y < max.y && b.max.y > min.y && b.min.z < max.z && b.max.z > min.z
        }.map { it.go }
    }

    private fun slab(o: Vector3f, d: Vector3f, b: Box): PhysicsHit? {
        var tMin = 0f
        var tMax = 1f
        var axisHit = -1
        var sign = 0f
        for (axis in 0..2) {
            val oa = o.get(axis); val da = d.get(axis); val lo = b.min.get(axis); val hi = b.max.get(axis)
            if (abs(da) < 1e-9f) {
                if (oa < lo || oa > hi) return null
                continue
            }
            var t1 = (lo - oa) / da
            var t2 = (hi - oa) / da
            var s = -1f
            if (t1 > t2) { val t = t1; t1 = t2; t2 = t; s = 1f }
            if (t1 > tMin) { tMin = t1; axisHit = axis; sign = s }
            tMax = minOf(tMax, t2)
            if (tMin > tMax) return null
        }
        val normal = Vector3f()
        if (axisHit >= 0) normal.setComponent(axisHit, sign) else normal.set(d).negate().normalize()
        return PhysicsHit(b.go, Vector3f(o).fma(tMin, d), normal, tMin)
    }
}

/** Slides along the floor at its velocity while dynamic; goes where it is placed while kinematic. */
internal class SlidingBody(start: Vector3f, velocity: Vector3f) : TraversalBody {
    val position = Vector3f(start)
    override val velocity = Vector3f(velocity)
    var yaw = 0f
    override val feet: Vector3f get() = Vector3f(position)
    override var kinematic = false

    override fun place(feet: Vector3f, velocity: Vector3f) {
        position.set(feet)
        this.velocity.set(velocity)
    }

    override fun face(yaw: Float) { this.yaw = yaw }

    fun integrate(dt: Float) {
        if (!kinematic) position.fma(dt, Vector3f(velocity.x, 0f, velocity.z))
    }

    val speed: Float get() = Vector3f(velocity.x, 0f, velocity.z).length()
}
