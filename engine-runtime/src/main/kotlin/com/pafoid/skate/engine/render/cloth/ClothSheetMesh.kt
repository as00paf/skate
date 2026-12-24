package com.pafoid.skate.engine.render.cloth

import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.math.sqrt

/**
 * A cloth grid of [rows] × [columns] particles as a smooth mesh that passes through every particle. The front layer
 * comes first, then the same vertices again facing back, so both sides are lit by their own normal. The image's top
 * edge is row 0.
 */
class ClothSheetMesh(private val rows: Int, private val columns: Int) {
    private val steps = stepsFor(rows * columns)
    private val down = SmoothAxis(rows, steps)
    private val across = SmoothAxis(columns, steps)
    private val layer = down.size * across.size
    private val world = FloatArray(layer * 3)
    private val toLocal = Matrix4f()
    private val blended = Vector3f()
    private val alongRow = Vector3f()
    private val alongColumn = Vector3f()
    private val normal = Vector3f()

    val positions = FloatArray(layer * 6)
    val normals = FloatArray(layer * 6)
    val tangents = FloatArray(layer * 6)
    val uvs = FloatArray(layer * 4)
    val indices = IntArray((down.size - 1) * (across.size - 1) * 12)

    init {
        require(rows >= 2 && columns >= 2) { "a cloth sheet needs at least 2 rows and 2 columns" }
        for (i in 0 until layer * 2) {
            uvs[i * 2] = (i % across.size).toFloat() / (across.size - 1)
            uvs[i * 2 + 1] = (i % layer / across.size).toFloat() / (down.size - 1)
        }
        fillIndices()
    }

    private fun fillIndices() {
        var o = 0
        fun triangle(a: Int, b: Int, c: Int) {
            indices[o++] = a; indices[o++] = b; indices[o++] = c
            indices[o++] = layer + a; indices[o++] = layer + c; indices[o++] = layer + b
        }
        for (r in 0 until down.size - 1) {
            for (c in 0 until across.size - 1) {
                val i = r * across.size + c
                val below = i + across.size
                triangle(i, below, i + 1)
                triangle(i + 1, below, below + 1)
            }
        }
    }

    /**
     * Follows [particles] (world space, row-major), in the local space of [objectToWorld]. False when that matrix has
     * no inverse (a zero scale): the mesh is left as it was.
     */
    fun update(particles: FloatArray, objectToWorld: Matrix4f): Boolean {
        require(particles.size == rows * columns * 3) { "expected ${rows * columns} particles" }
        val determinant = objectToWorld.determinant3x3()
        if (!determinant.isFinite() || determinant == 0f) return false
        objectToWorld.invertAffine(toLocal)
        smooth(particles)
        for (r in 0 until down.size) for (c in 0 until across.size) writeVertex(r, c)
        return true
    }

    private fun smooth(particles: FloatArray) {
        for (r in 0 until down.size) {
            for (c in 0 until across.size) {
                blend(particles, r, c)
                put(world, r * across.size + c, blended)
            }
        }
    }

    private fun blend(particles: FloatArray, r: Int, c: Int) {
        blended.zero()
        for (k in 0 until SmoothAxis.TAPS * SmoothAxis.TAPS) {
            val i = k / SmoothAxis.TAPS
            val j = k % SmoothAxis.TAPS
            val p = (down.index(r, i) * columns + across.index(c, j)) * 3
            val weight = down.weight(r, i) * across.weight(c, j)
            blended.add(particles[p] * weight, particles[p + 1] * weight, particles[p + 2] * weight)
        }
    }

    /** The shader turns normals by the object's matrix, not its inverse transpose: they go back through its inverse. */
    private fun writeVertex(r: Int, c: Int) {
        difference(r, maxOf(c - 1, 0), r, minOf(c + 1, across.size - 1), alongRow)
        difference(maxOf(r - 1, 0), c, minOf(r + 1, down.size - 1), c, alongColumn)
        alongColumn.cross(alongRow, normal)
        toLocal.transformDirection(unit(normal, 0f, 0f, 1f))
        toLocal.transformDirection(unit(alongRow, 1f, 0f, 0f))
        unit(normal, 0f, 0f, 1f)
        unit(alongRow, 1f, 0f, 0f)
        val i = r * across.size + c
        val o = i * 3
        alongColumn.set(world[o], world[o + 1], world[o + 2])
        put(positions, i, toLocal.transformPosition(alongColumn))
        put(normals, i, normal)
        put(tangents, i, alongRow)
        put(positions, layer + i, alongColumn)
        put(normals, layer + i, normal.negate())
        put(tangents, layer + i, alongRow)
    }

    private fun difference(r0: Int, c0: Int, r1: Int, c1: Int, out: Vector3f) {
        val a = (r0 * across.size + c0) * 3
        val b = (r1 * across.size + c1) * 3
        out.set(world[b] - world[a], world[b + 1] - world[a + 1], world[b + 2] - world[a + 2])
    }

    private fun unit(v: Vector3f, x: Float, y: Float, z: Float): Vector3f {
        val length = sqrt(v.lengthSquared())
        return if (length > MIN_LENGTH) v.div(length) else v.set(x, y, z)
    }

    private fun put(out: FloatArray, vertex: Int, v: Vector3f) {
        out[vertex * 3] = v.x; out[vertex * 3 + 1] = v.y; out[vertex * 3 + 2] = v.z
    }

    companion object {
        private const val MIN_LENGTH = 1e-12f
        private const val FEW_PARTICLES = 128
        private const val MANY_PARTICLES = 400

        /** Mesh segments between two particles: fewer for a dense grid, which is smooth already. */
        fun stepsFor(particles: Int): Int = when {
            particles <= FEW_PARTICLES -> 4
            particles <= MANY_PARTICLES -> 2
            else -> 1
        }
    }
}

/** Catmull-Rom weights of [count] points, [steps] samples per segment; past the ends the line goes on straight. */
private class SmoothAxis(count: Int, steps: Int) {
    val size = (count - 1) * steps + 1
    private val indices = IntArray(size * TAPS)
    private val weights = FloatArray(size * TAPS)

    init {
        for (s in 0 until size) {
            val segment = minOf(s / steps, count - 2)
            val t = (s - segment * steps).toFloat() / steps
            val t2 = t * t
            val t3 = t2 * t
            val spline = floatArrayOf(
                (-t3 + 2f * t2 - t) / 2f, (3f * t3 - 5f * t2 + 2f) / 2f, (-3f * t3 + 4f * t2 + t) / 2f, (t3 - t2) / 2f,
            )
            if (segment == 0) {
                spline[1] += 2f * spline[0]
                spline[2] -= spline[0]
                spline[0] = 0f
            }
            if (segment == count - 2) {
                spline[2] += 2f * spline[3]
                spline[1] -= spline[3]
                spline[3] = 0f
            }
            for (k in 0 until TAPS) {
                indices[s * TAPS + k] = (segment - 1 + k).coerceIn(0, count - 1)
                weights[s * TAPS + k] = spline[k]
            }
        }
    }

    fun index(sample: Int, tap: Int): Int = indices[sample * TAPS + tap]

    fun weight(sample: Int, tap: Int): Float = weights[sample * TAPS + tap]

    companion object {
        const val TAPS = 4
    }
}
