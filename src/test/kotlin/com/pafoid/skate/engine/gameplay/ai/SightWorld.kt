package com.pafoid.skate.engine.gameplay.ai

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Scene queries over axis-aligned boxes, for rays in any direction; counts the rays cast. */
class SightWorld : ScenePhysicsQueries {
    class Box(val go: GameObject, val min: Vector3f, val max: Vector3f)

    val boxes = ArrayList<Box>()
    var rays = 0

    fun box(go: GameObject, min: Vector3f, max: Vector3f) = Box(go, min, max).also { boxes += it }

    override fun raycastAll(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): List<PhysicsHit> {
        rays++
        val d = Vector3f(to).sub(from)
        return boxes.mapNotNull { b -> enter(from, d, b)?.let { t -> PhysicsHit(b.go, Vector3f(d).mul(t).add(from), Vector3f(), t) } }
            .sortedBy { it.fraction }
    }

    override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?) =
        raycastAll(from, to, layerMask, excludeBody).firstOrNull()

    override fun shapeCast(shape: ColliderShape, from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? = null

    override fun overlap(shape: ColliderShape, position: Vector3f, rotation: Quaternionf, layerMask: Int, excludeBody: IPhysicsBody3D?): List<GameObject> = emptyList()

    /** Fraction (0..1) along [d] from [o] where the segment enters [b]; null when it misses. */
    private fun enter(o: Vector3f, d: Vector3f, b: Box): Float? {
        var t0 = 0f
        var t1 = 1f
        for (axis in 0..2) {
            val origin = o[axis]
            val dir = d[axis]
            val lo = b.min[axis]
            val hi = b.max[axis]
            if (abs(dir) < 1e-9f) {
                if (origin < lo || origin > hi) return null
                continue
            }
            val a = (lo - origin) / dir
            val c = (hi - origin) / dir
            t0 = max(t0, min(a, c))
            t1 = min(t1, max(a, c))
            if (t0 > t1) return null
        }
        return t0
    }
}
