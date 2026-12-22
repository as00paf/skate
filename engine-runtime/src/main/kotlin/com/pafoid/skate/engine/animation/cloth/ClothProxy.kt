package com.pafoid.skate.engine.animation.cloth

import com.pafoid.skate.engine.animation.retarget.JointRemap
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.physics3d.cloth.ClothProfile
import com.pafoid.skate.engine.physics3d.cloth.ClothShape
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The simulated grid of a garment, row-major with the pinned row on top. [positions] are the particles in the wearer's
 * model space at the bind pose. [anchorJoints] and [anchorWeights] hold four wearer bones per particle: what it follows
 * without simulation. A pinned particle follows a single bone.
 */
class ClothProxy internal constructor(
    val rows: Int,
    val columns: Int,
    val shape: ClothShape,
    val positions: FloatArray,
    val anchorJoints: IntArray,
    val anchorWeights: FloatArray,
) {
    val particleCount: Int get() = rows * columns

    internal fun frames() = ClothFrames(rows, columns, shape == ClothShape.CYLINDER)
}

/** [joints] are the wearer's bone indices, one array per part. */
internal class ProxyLayout(
    private val parts: List<MeshPart>,
    private val joints: List<IntArray>,
    private val region: ClothRegion,
    private val profile: ClothProfile,
) {
    private val cylinder = profile.shape == ClothShape.CYLINDER
    private val rows = profile.rows.coerceAtLeast(2)
    private val columns = profile.columns.coerceAtLeast(if (cylinder) 3 else 2)

    fun build(axis: Vector3f, wearerBones: Int, cutBone: Int, pins: List<Int>): ClothProxy {
        val surface = if (cylinder) CylinderSurface(axis, columns) else PlaneSurface(freePoints(), columns)
        val samples = samples(surface)
        val n = rows * columns
        val positions = FloatArray(n * 3)
        val anchorJoints = IntArray(n * JointRemap.SLOTS)
        val anchorWeights = FloatArray(n * JointRemap.SLOTS)
        val byBone = FloatArray(wearerBones)
        val influences = Influences(wearerBones)
        val tmp = Vector3f()
        for (i in 0 until n) {
            byBone.fill(0f)
            val row = i / columns
            val depth = gather(samples, surface, row, i % columns, byBone)
            val y = region.top - (region.top - region.bottom) * row / (rows - 1)
            surface.point(i % columns, y, depth, tmp)
            positions[i * 3] = tmp.x
            positions[i * 3 + 1] = tmp.y
            positions[i * 3 + 2] = tmp.z

            influences.clear()
            byBone.forEachIndexed { bone, w -> influences.add(bone, w) }
            val slot = i * JointRemap.SLOTS
            if (!influences.write(anchorJoints, anchorWeights, slot)) follow(cutBone, anchorJoints, anchorWeights, slot)
            if (row == 0) {
                val forced = pins.getOrElse(i) { -1 }
                follow(if (forced >= 0) forced else anchorJoints[slot], anchorJoints, anchorWeights, slot)
            }
        }
        return ClothProxy(rows, columns, profile.shape, positions, anchorJoints, anchorWeights)
    }

    private fun follow(bone: Int, joints: IntArray, weights: FloatArray, slot: Int) {
        joints.fill(0, slot, slot + JointRemap.SLOTS)
        weights.fill(0f, slot, slot + JointRemap.SLOTS)
        joints[slot] = bone
        weights[slot] = 1f
    }

    private class Sample(val part: Int, val vertex: Int, val u: Float, val v: Float, val depth: Float)

    private fun samples(surface: Surface): List<Sample> {
        val out = ArrayList<Sample>()
        val height = region.top - region.bottom
        region.forEachFree { p, v ->
            val o = v * 3
            val xyz = parts[p].vertices
            val row = (region.top - xyz[o + 1]) / height * (rows - 1)
            out += Sample(p, v, surface.column(xyz[o], xyz[o + 2]), row, surface.depth(xyz[o], xyz[o + 2]))
        }
        return out
    }

    /** Mean depth of the vertices around a grid point (Gaussian in grid cells); adds their bone weights to [byBone]. */
    private fun gather(samples: List<Sample>, surface: Surface, row: Int, column: Int, byBone: FloatArray): Float {
        var depth = 0f
        var total = 0f
        for (s in samples) {
            val du = surface.columnDistance(s.u, column)
            val dv = s.v - row
            val k = exp(-(du * du + dv * dv) * KERNEL_SHARPNESS) + KERNEL_FLOOR
            depth += k * s.depth
            total += k
            val weights = parts[s.part].weights
            for (slot in s.vertex * JointRemap.SLOTS until (s.vertex + 1) * JointRemap.SLOTS) {
                if (weights[slot] > 0f) byBone[joints[s.part][slot]] += k * weights[slot]
            }
        }
        return depth / total
    }

    private fun freePoints(): List<Vector3f> {
        val out = ArrayList<Vector3f>()
        region.forEachFree { p, v ->
            val xyz = parts[p].vertices
            out += Vector3f(xyz[v * 3], xyz[v * 3 + 1], xyz[v * 3 + 2])
        }
        return out
    }

    private companion object {
        const val KERNEL_SHARPNESS = 4f

        /** Gives a grid point far from every vertex the garment's mean depth instead of none. */
        const val KERNEL_FLOOR = 1e-9f
    }
}

/** A vertical surface with a column coordinate along it and a depth across it. */
private interface Surface {
    fun column(x: Float, z: Float): Float
    fun depth(x: Float, z: Float): Float
    fun columnDistance(u: Float, column: Int): Float
    fun point(column: Int, y: Float, depth: Float, out: Vector3f): Vector3f
}

/** Columns by angle around the vertical line through [axis], depth is the radius. */
private class CylinderSurface(private val axis: Vector3f, private val columns: Int) : Surface {
    override fun column(x: Float, z: Float) = atan2(z - axis.z, x - axis.x) / TURN * columns

    override fun depth(x: Float, z: Float): Float {
        val dx = x - axis.x
        val dz = z - axis.z
        return sqrt(dx * dx + dz * dz)
    }

    override fun columnDistance(u: Float, column: Int): Float {
        val d = u - column
        return d - (d / columns).roundToInt() * columns
    }

    override fun point(column: Int, y: Float, depth: Float, out: Vector3f): Vector3f {
        val angle = TURN * column / columns
        return out.set(axis.x + cos(angle) * depth, y, axis.z + sin(angle) * depth)
    }

    private companion object {
        const val TURN = (2 * PI).toFloat()
    }
}

/** Columns along the widest horizontal direction of the points, from edge to edge; depth is across it. */
private class PlaneSurface(points: List<Vector3f>, private val columns: Int) : Surface {
    private val dirX: Float
    private val dirZ: Float
    private val start: Float
    private val width: Float

    init {
        val mean = points.fold(Vector3f()) { sum, p -> sum.add(p) }.div(points.size.toFloat())
        var xx = 0f
        var zz = 0f
        var xz = 0f
        for (p in points) {
            val dx = p.x - mean.x
            val dz = p.z - mean.z
            xx += dx * dx
            zz += dz * dz
            xz += dx * dz
        }
        val angle = 0.5f * atan2(2f * xz, xx - zz)
        dirX = cos(angle)
        dirZ = sin(angle)
        start = points.minOf { along(it.x, it.z) }
        width = (points.maxOf { along(it.x, it.z) } - start).coerceAtLeast(1e-4f)
    }

    private fun along(x: Float, z: Float) = x * dirX + z * dirZ

    override fun column(x: Float, z: Float) = (along(x, z) - start) / width * (columns - 1)

    override fun depth(x: Float, z: Float) = z * dirX - x * dirZ

    override fun columnDistance(u: Float, column: Int) = u - column

    override fun point(column: Int, y: Float, depth: Float, out: Vector3f): Vector3f {
        val s = start + width * column / (columns - 1)
        return out.set(s * dirX - depth * dirZ, y, s * dirZ + depth * dirX)
    }
}
