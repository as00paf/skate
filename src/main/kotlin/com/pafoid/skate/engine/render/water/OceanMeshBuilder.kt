package com.pafoid.skate.engine.render.water

import kotlin.math.abs
import kotlin.math.floor

/**
 * The infinite ocean's camera-following clipmap (REN-29 §6.7), pure: three static meshes in grid units, and the
 * per-frame ring placement ([place]). Nothing is uploaded per frame; only the ring uniforms change.
 *
 * - **Patch:** [QUADS] × [QUADS] quads, vertices at integer grid coordinates −[HALF]..[HALF], for the innermost ring
 *   drawn.
 * - **Ring:** the same grid with a hole of ±[HOLE] quads, for every outer ring. Ring r has twice the quad size of ring
 *   r − 1 and is snapped to twice its own quad size, so the ring inside it is off-centre by at most one of its quads.
 *   The hole is one quad smaller than the inner ring's extent (±[HALF] inner quads = ±16 outer quads), so rings
 *   always overlap a little and never leave a crack. The overlap is where the inner ring has geomorphed onto the
 *   outer ring's grid, so both draw the same surface there.
 * - **Skirt:** a flat square annulus from the last ring to the far plane, at sea level ([SKIRT_OUTER] flags the outer
 *   vertices in `y`).
 *
 * Patch and ring indices are grouped by quadrant (−x−z, +x−z, −x+z, +x+z) so the renderer culls each quadrant:
 * at most 8 rings × 4 + 1 = 33 draws.
 */
object OceanMeshBuilder {
    const val QUADS = 64
    const val HALF = QUADS / 2
    const val HOLE = HALF / 2 - 1
    const val RINGS = 8

    /** Outer skirt vertices carry this in `y` (inner ones 0); the shader scales them to the far plane. */
    const val SKIRT_OUTER = 1f

    /** Rings whose quads are smaller than the camera height above the sea divided by this are skipped. */
    const val HEIGHT_RATIO = 200f

    /**
     * A mesh in grid units, `x y z` per vertex (WATER layout); [quadrantFirst] / [quadrantCount] are index ranges.
     */
    class Mesh(val vertices: FloatArray, val indices: IntArray, val quadrantFirst: IntArray, val quadrantCount: IntArray) {
        val vertexCount: Int get() = vertices.size / 3
    }

    fun patch(): Mesh = grid(hole = -1)

    fun ring(): Mesh = grid(hole = HOLE)

    fun skirt(): Mesh {
        val v = FloatArray(8 * 3)
        val corners = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, 1f)
        for (k in 0 until 4) {
            v[k * 3] = corners[k * 2]; v[k * 3 + 2] = corners[k * 2 + 1]
            v[(k + 4) * 3] = corners[k * 2]; v[(k + 4) * 3 + 1] = SKIRT_OUTER; v[(k + 4) * 3 + 2] = corners[k * 2 + 1]
        }
        val idx = IntArray(4 * 6)
        for (k in 0 until 4) {
            val a = k; val b = (k + 1) % 4; val c = b + 4; val d = a + 4
            intArrayOf(a, d, c, a, c, b).copyInto(idx, k * 6)
        }
        return Mesh(v, idx, intArrayOf(0, 0, 0, 0), intArrayOf(idx.size, 0, 0, 0))
    }

    private fun grid(hole: Int): Mesh {
        val side = QUADS + 1
        val v = FloatArray(side * side * 3)
        for (j in 0 until side) for (i in 0 until side) {
            val o = (j * side + i) * 3
            v[o] = (i - HALF).toFloat(); v[o + 2] = (j - HALF).toFloat()
        }
        val perQuadrant = Array(4) { ArrayList<Int>() }
        for (j in 0 until QUADS) for (i in 0 until QUADS) {
            val x0 = i - HALF; val z0 = j - HALF
            // The quad [x0, x0 + 1] × [z0, z0 + 1] lies in the hole
            if (hole >= 0 && x0 >= -hole && x0 + 1 <= hole && z0 >= -hole && z0 + 1 <= hole) continue
            val a = j * side + i; val b = a + 1; val c = a + side; val d = c + 1
            val q = (if (x0 >= 0) 1 else 0) + (if (z0 >= 0) 2 else 0)
            // Alternate the diagonal so the grid is symmetric
            if ((i + j) % 2 == 0) perQuadrant[q] += listOf(a, c, d, a, d, b) else perQuadrant[q] += listOf(a, c, b, b, c, d)
        }
        val first = IntArray(4); val count = IntArray(4)
        val idx = IntArray(perQuadrant.sumOf { it.size })
        var n = 0
        for (q in 0 until 4) {
            first[q] = n; count[q] = perQuadrant[q].size
            for (k in perQuadrant[q]) idx[n++] = k
        }
        return Mesh(v, idx, first, count)
    }

    /** One ring to draw this frame. */
    class Ring {
        var originX = 0f
        var originZ = 0f
        var quadSize = 0f
        /** Draw the full patch (the innermost ring drawn) instead of the ring with a hole. */
        var patch = false
        val halfExtent: Float get() = HALF * quadSize
    }

    /** Rings to draw this frame, innermost first ([count] used), and the skirt's inner half-size around the last one. */
    class Placement {
        val rings = Array(RINGS) { Ring() }
        var count = 0
        var skirtInner = 0f
        val last: Ring get() = rings[count - 1]
    }

    /**
     * Places the rings around the camera at ([cameraX], [cameraY], [cameraZ]) for an ocean at [seaLevel] whose
     * innermost quad is [quadSize] m. Rings whose quads are under the camera height / [HEIGHT_RATIO] are skipped
     * (flying high makes no tiny triangles); the outermost ring is always drawn.
     */
    fun place(cameraX: Float, cameraY: Float, cameraZ: Float, seaLevel: Float, quadSize: Float, out: Placement): Placement {
        val minQuad = abs(cameraY - seaLevel) / HEIGHT_RATIO
        out.count = 0
        var q = quadSize
        for (r in 0 until RINGS) {
            if (q >= minQuad || r == RINGS - 1) {
                val ring = out.rings[out.count]
                ring.quadSize = q
                ring.originX = snap(cameraX, 2f * q)
                ring.originZ = snap(cameraZ, 2f * q)
                ring.patch = out.count == 0
                out.count++
            }
            q *= 2f
        }
        val last = out.last
        out.skirtInner = last.halfExtent - last.quadSize
        return out
    }

    /** [v] snapped down to a multiple of [step]. */
    fun snap(v: Float, step: Float): Float = floor(v / step) * step

    /**
     * How far a vertex at world ([x], [z]) of [ring] has geomorphed onto the next ring's grid, 0..1: 0 in the inner
     * 55 % of the ring, 1 from 80 % out, measured from the camera (mirrors the `OCEAN` vertex shader). Where two rings
     * overlap, the inner one must be fully morphed and the outer one not at all, or their edges differ and the sky
     * shows through (REN-84): the overlap lies 13 to 17 outer quads from the camera, which is at least 81 % of the
     * inner ring and at most 53 % of the outer one.
     */
    fun morph(ring: Ring, cameraX: Float, cameraZ: Float, x: Float, z: Float): Float {
        val d = maxOf(abs(x - cameraX), abs(z - cameraZ)) / ring.halfExtent
        return ((d - MORPH_START) / MORPH_RANGE).coerceIn(0f, 1f)
    }

    const val MORPH_START = 0.55f
    const val MORPH_RANGE = 0.25f
}
