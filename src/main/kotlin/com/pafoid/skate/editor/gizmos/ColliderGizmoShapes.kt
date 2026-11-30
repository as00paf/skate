package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.Collider3D
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.ecs.components.CustomCollider3D
import com.pafoid.skate.engine.ecs.components.CylinderCollider3D
import com.pafoid.skate.engine.ecs.components.MeshCollider3D
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure geometry of the collider gizmo (PHY-31), in the collider's object space (offset included, before the object's
 * world matrix): wireframe segments, handle positions, and what dragging a handle does to the collider.
 */
object ColliderGizmoShapes {
    /** Segments per full circle of round shapes. */
    private const val CIRCLE_SEGMENTS = 24

    /** Smallest box half extent, radius or cylinder height a handle drag can reach. */
    const val MIN_SIZE = 0.01f

    /** A handle: where it sits, and the object-space direction a drag moves it along (unit; zero for [Kind.OFFSET]). */
    data class Handle(val kind: Kind, val position: Vector3f, val direction: Vector3f)

    enum class Kind {
        /** Moves the whole collider (its offset), in the view plane. */
        OFFSET,

        /** A box face: resizes that side, the opposite face stays put. */
        FACE,

        /** A capsule or cylinder side: changes the radius (symmetric). */
        RADIUS,

        /** A capsule or cylinder end: changes the height, the other end stays put. */
        END,
    }

    private fun axisVector(axis: Int, length: Float = 1f): Vector3f = when (axis) {
        0 -> Vector3f(length, 0f, 0f)
        2 -> Vector3f(0f, 0f, length)
        else -> Vector3f(0f, length, 0f)
    }

    /** The two axes perpendicular to [axis]. */
    private fun sideAxes(axis: Int): Pair<Int, Int> = when (axis) {
        0 -> 1 to 2
        2 -> 0 to 1
        else -> 0 to 2
    }

    /** Wireframe of [collider] as segment end points (pairs: a0, b0, a1, b1, ...). */
    fun segments(collider: Collider3D): List<Vector3f> {
        val o = collider.offset
        val out = ArrayList<Vector3f>()
        fun seg(a: Vector3f, b: Vector3f) {
            out += Vector3f(a).add(o); out += Vector3f(b).add(o)
        }
        when (collider) {
            is BoxCollider3D -> {
                val h = collider.halfExtents
                val c = List(8) { i -> Vector3f(if (i and 1 == 0) -h.x else h.x, if (i and 2 == 0) -h.y else h.y, if (i and 4 == 0) -h.z else h.z) }
                for (i in 0 until 8) for (bit in intArrayOf(1, 2, 4)) if (i and bit == 0) seg(c[i], c[i or bit])
            }
            is CapsuleCollider3D -> round(collider.radius, collider.height / 2f, collider.axis, capped = true, ::seg)
            is CylinderCollider3D -> round(collider.radius, collider.height / 2f, collider.axis, capped = false, ::seg)
            is MeshCollider3D -> collider.indices.chunked(3).filter { it.size == 3 }.forEach { t ->
                val v = t.mapNotNull { collider.vertices.getOrNull(it) }
                if (v.size == 3) { seg(v[0], v[1]); seg(v[1], v[2]); seg(v[2], v[0]) }
            }
            is CustomCollider3D -> pointCrosses(collider.hullPoints, ::seg)
            is CompoundHullCollider3D -> pointCrosses(collider.hulls.flatten(), ::seg)
        }
        return out
    }

    /** Rings at both ends of a round shape, four side lines, and for a capsule the arcs of its end caps. */
    private fun round(radius: Float, half: Float, axis: Int, capped: Boolean, seg: (Vector3f, Vector3f) -> Unit) {
        val (u, v) = sideAxes(axis)
        val along = axisVector(axis)
        fun point(angle: Float, r: Float, h: Float) =
            axisVector(u, cos(angle) * r).add(axisVector(v, sin(angle) * r)).add(Vector3f(along).mul(h))
        val step = (2 * PI / CIRCLE_SEGMENTS).toFloat()
        for (end in floatArrayOf(-half, half)) {
            for (i in 0 until CIRCLE_SEGMENTS) seg(point(i * step, radius, end), point((i + 1) * step, radius, end))
        }
        for (i in 0 until 4) seg(point(i * PI.toFloat() / 2f, radius, -half), point(i * PI.toFloat() / 2f, radius, half))
        if (!capped) return
        // Half circles over each end, in the two planes containing the axis
        for (sign in floatArrayOf(-1f, 1f)) for (side in intArrayOf(u, v)) {
            val s = axisVector(side)
            fun arc(a: Float) = Vector3f(s).mul(cos(a) * radius).add(Vector3f(along).mul(sign * (half + sin(a) * radius)))
            val n = CIRCLE_SEGMENTS / 2
            for (i in 0 until n) seg(arc(i * step), arc((i + 1) * step))
        }
    }

    private fun pointCrosses(points: List<Vector3f>, seg: (Vector3f, Vector3f) -> Unit) {
        val size = 0.05f
        for (p in points) for (axis in 0..2) seg(Vector3f(p).sub(axisVector(axis, size)), Vector3f(p).add(axisVector(axis, size)))
    }

    /** Handles of [collider]: always the offset handle at its centre, then size handles for primitive shapes. */
    fun handles(collider: Collider3D): List<Handle> {
        val o = collider.offset
        val out = arrayListOf(Handle(Kind.OFFSET, Vector3f(o), Vector3f()))
        fun add(kind: Kind, dir: Vector3f, distance: Float) =
            out.add(Handle(kind, Vector3f(dir).mul(distance).add(o), Vector3f(dir)))
        when (collider) {
            is BoxCollider3D -> for (axis in 0..2) for (sign in floatArrayOf(1f, -1f)) {
                add(Kind.FACE, axisVector(axis, sign), collider.halfExtents[axis])
            }
            is CapsuleCollider3D -> roundHandles(collider.axis, collider.radius, collider.height / 2f + collider.radius, ::add)
            is CylinderCollider3D -> roundHandles(collider.axis, collider.radius, collider.height / 2f, ::add)
        }
        return out
    }

    private fun roundHandles(axis: Int, radius: Float, endDistance: Float, add: (Kind, Vector3f, Float) -> Unit) {
        for (sign in floatArrayOf(1f, -1f)) add(Kind.END, axisVector(axis, sign), endDistance)
        val (u, v) = sideAxes(axis)
        for (side in intArrayOf(u, v)) for (sign in floatArrayOf(1f, -1f)) add(Kind.RADIUS, axisVector(side, sign), radius)
    }

    /** The collider values a drag starts from (copies), so every frame applies the total drag to the same start. */
    data class Start(val offset: Vector3f, val halfExtents: Vector3f, val radius: Float, val height: Float) {
        companion object {
            fun of(collider: Collider3D) = Start(
                Vector3f(collider.offset),
                (collider as? BoxCollider3D)?.halfExtents?.let(::Vector3f) ?: Vector3f(),
                when (collider) { is CapsuleCollider3D -> collider.radius; is CylinderCollider3D -> collider.radius; else -> 0f },
                when (collider) { is CapsuleCollider3D -> collider.height; is CylinderCollider3D -> collider.height; else -> 0f },
            )
        }
    }

    /**
     * Applies a size drag of [handle] by [distance] object-space units along its direction (outward = positive) to
     * [collider], from [start]. Faces and ends keep the opposite side in place, so they also move the offset.
     */
    fun resize(collider: Collider3D, handle: Handle, start: Start, distance: Float) {
        val dir = handle.direction
        when (handle.kind) {
            Kind.FACE -> if (collider is BoxCollider3D) {
                val axis = dominantAxis(dir)
                val half = (start.halfExtents[axis] + distance / 2f).coerceAtLeast(MIN_SIZE)
                val grown = half - start.halfExtents[axis]
                collider.halfExtents.setComponent(axis, half)
                collider.offset.set(start.offset).add(Vector3f(dir).mul(grown))
            }
            Kind.RADIUS -> when (collider) {
                is CapsuleCollider3D -> collider.radius = (start.radius + distance).coerceAtLeast(MIN_SIZE)
                is CylinderCollider3D -> collider.radius = (start.radius + distance).coerceAtLeast(MIN_SIZE)
                else -> Unit
            }
            Kind.END -> {
                val (minHeight, set) = when (collider) {
                    is CapsuleCollider3D -> 0f to { h: Float -> collider.height = h }
                    is CylinderCollider3D -> MIN_SIZE to { h: Float -> collider.height = h }
                    else -> return
                }
                val height = (start.height + distance).coerceAtLeast(minHeight)
                set(height)
                collider.offset.set(start.offset).add(Vector3f(dir).mul((height - start.height) / 2f))
            }
            Kind.OFFSET -> Unit
        }
    }

    private fun dominantAxis(v: Vector3f): Int = v.absolute(Vector3f()).maxComponent()
}
