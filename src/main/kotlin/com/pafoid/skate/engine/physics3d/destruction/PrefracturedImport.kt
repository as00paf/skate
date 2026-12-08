package com.pafoid.skate.engine.physics3d.destruction

import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.ecs.components.MIN_HULL_POINTS
import com.pafoid.skate.engine.physics3d.ModelColliders
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Builds a [FractureData] from a pre-fractured model (PHY-29 §6.2, slice 29b): a model whose mesh parts are the pieces,
 * as Blender's Cell Fracture add-on exports them. Each part with enough points becomes a piece with its convex hull,
 * volume and centre of mass. Pure: the editor calls it on a loaded model and saves the result as the `.skfracture`.
 */
object PrefracturedImport {

    /** The fracture data, and what could not be imported exactly. */
    class Result(
        val data: FractureData,
        /** Parts left out: too few distinct points for a hull (a stray edge or point), by name or `#index`. */
        val skipped: List<String>,
        /** Parts whose surface is not closed: their volume and centre come from their bounding box instead. */
        val approximated: List<String>,
    )

    /** Default rule for anchored pieces: the part's name contains "anchor" (e.g. `Statue_base_anchor`). */
    val ANCHOR_BY_NAME: (String) -> Boolean = { it.contains("anchor", ignoreCase = true) }

    fun build(
        model: `3dModel`,
        modelReference: String,
        interiorMaterial: String = "",
        anchored: (String) -> Boolean = ANCHOR_BY_NAME,
    ): Result = build(model.mesh, modelReference, interiorMaterial, anchored)

    fun build(
        parts: List<MeshPart>,
        modelReference: String,
        interiorMaterial: String = "",
        anchored: (String) -> Boolean = ANCHOR_BY_NAME,
    ): Result {
        val pieces = ArrayList<FracturePiece>()
        val skipped = ArrayList<String>()
        val approximated = ArrayList<String>()
        parts.forEachIndexed { index, part ->
            val label = part.name.ifEmpty { "#$index" }
            val points = ModelColliders.points(part)
            val hull = ModelColliders.hullPoints(points, FracturePiece.MAX_HULL_POINTS)
            if (hull.size < MIN_HULL_POINTS) {
                skipped += label
                return@forEachIndexed
            }
            val solid = solidProperties(part, points)
            val (volume, center) = solid ?: boxProperties(points).also { approximated += label }
            pieces += FracturePiece(part.name, index, hull, center, volume, anchored(part.name))
        }
        return Result(FractureData(model = modelReference, interiorMaterial = interiorMaterial, pieces = pieces), skipped, approximated)
    }

    /**
     * Volume and centre of mass of a closed triangle surface, summed over the tetrahedra from the origin to each
     * triangle (the winding's sign cancels out); null when the surface is open or encloses nothing.
     */
    internal fun solidProperties(part: MeshPart, points: List<Vector3f>): Pair<Float, Vector3f>? {
        val indices = part.indices.takeIf { it.isNotEmpty() } ?: IntArray(points.size) { it }
        if (indices.size < 12 || indices.size % 3 != 0 || !isClosed(indices, points)) return null
        var volume = 0.0
        var cx = 0.0
        var cy = 0.0
        var cz = 0.0
        for (t in indices.indices step 3) {
            val a = points[indices[t]]
            val b = points[indices[t + 1]]
            val c = points[indices[t + 2]]
            // Six times the signed volume of the tetrahedron (origin, a, b, c)
            val v = a.x.toDouble() * (b.y * c.z - b.z * c.y) - a.y.toDouble() * (b.x * c.z - b.z * c.x) +
                a.z.toDouble() * (b.x * c.y - b.y * c.x)
            volume += v
            cx += v * (a.x + b.x + c.x)
            cy += v * (a.y + b.y + c.y)
            cz += v * (a.z + b.z + c.z)
        }
        if (abs(volume) < MIN_SIX_VOLUME) return null
        val center = Vector3f((cx / (4 * volume)).toFloat(), (cy / (4 * volume)).toFloat(), (cz / (4 * volume)).toFloat())
        return (abs(volume) / 6.0).toFloat() to center
    }

    /**
     * True when every edge, after welding vertices at the same position (UV and normal seams split them), is shared by
     * exactly two triangles.
     */
    internal fun isClosed(indices: IntArray, points: List<Vector3f>): Boolean {
        val welded = HashMap<Triple<Long, Long, Long>, Int>()
        val id = IntArray(points.size) { i ->
            val p = points[i]
            welded.getOrPut(Triple(quantize(p.x), quantize(p.y), quantize(p.z))) { welded.size }
        }
        val edges = HashMap<Long, Int>()
        for (t in indices.indices step 3) {
            for (k in 0 until 3) {
                val a = id[indices[t + k]]
                val b = id[indices[t + (k + 1) % 3]]
                if (a == b) continue
                val key = minOf(a, b).toLong() shl 32 or maxOf(a, b).toLong()
                edges[key] = (edges[key] ?: 0) + 1
            }
        }
        return edges.isNotEmpty() && edges.values.all { it == 2 }
    }

    /** Bounding-box volume and centre: the fallback for open surfaces (masses are then only roughly right). */
    private fun boxProperties(points: List<Vector3f>): Pair<Float, Vector3f> {
        val min = Vector3f(points[0])
        val max = Vector3f(points[0])
        points.forEach { min.min(it); max.max(it) }
        val size = Vector3f(max).sub(min)
        return size.x * size.y * size.z to Vector3f(min).add(max).mul(0.5f)
    }

    private fun quantize(v: Float): Long = (v / WELD_DISTANCE).roundToLong()

    private const val WELD_DISTANCE = 1e-5f
    private const val MIN_SIX_VOLUME = 1e-12
}
