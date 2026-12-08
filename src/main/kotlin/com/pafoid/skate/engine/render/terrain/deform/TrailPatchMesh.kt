package com.pafoid.skate.engine.render.terrain.deform

import com.pafoid.skate.engine.terrain.TerrainChunkData
import com.pafoid.skate.engine.terrain.TerrainLayout
import com.pafoid.skate.engine.terrain.surface.TrailStore
import com.pafoid.skate.engine.terrain.surface.TrailTile
import org.joml.Vector3f
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The trail patch mesh (REN-44 §4.3, Q5, REN-63), pure: a [QUADS]² grid at [STEP] m ([SIDE] m square) under the
 * camera that replaces the 1 m terrain mesh where deep surfaces (snow, mud: sink depth above [DEEP_SINK]) carry
 * trails, so the vertex shader can displace it by the trail depth at 25 cm and tracks get real depth.
 *
 * The patch is split along chunk borders into [Piece]s, one per resident chunk it overlaps: each piece is drawn with
 * its chunk's uniforms (corner, splat layer), and its vertices use the chunk's grid coordinates (fractional), so the
 * terrain shader shades it exactly like the chunk. Heights are interpolated on the chunk's LOD 0 triangles (the
 * (i, j)–(i+1, j+1) diagonal), so the undisplaced patch lies exactly on the terrain surface.
 *
 * Vertex layout matches `VertexLayouts.TERRAIN`: [grid] (i, j, skirt = 0) and [stream] (height, normal x, normal z,
 * biome). All coordinates are terrain-local metres.
 */
class TrailPatchMesh {
    /** The quads of one chunk: indices [firstIndex] until [firstIndex] + [indexCount]. */
    class Piece(val cx: Int, val cz: Int, val firstIndex: Int, val indexCount: Int)

    var grid = FloatArray(0)
        private set
    var stream = FloatArray(0)
        private set
    var indices = IntArray(0)
        private set
    var vertexCount = 0
        private set
    var indexCount = 0
        private set
    val pieces = ArrayList<Piece>()

    /** Terrain-local corner of the patch; NaN before the first [build]. */
    var originX = Float.NaN
        private set
    var originZ = Float.NaN
        private set

    private val normal = Vector3f()
    private val n00 = Vector3f()
    private val n10 = Vector3f()
    private val n01 = Vector3f()
    private val n11 = Vector3f()

    /**
     * Builds the pieces of the patch with corner ([originX], [originZ]) over the chunks [chunkAt] returns (null: not
     * resident, no piece). Returns true when at least one piece exists.
     */
    fun build(originX: Float, originZ: Float, layout: TerrainLayout, chunkAt: (cx: Int, cz: Int) -> TerrainChunkData?): Boolean {
        this.originX = originX
        this.originZ = originZ
        pieces.clear()
        vertexCount = 0
        indexCount = 0
        val size = layout.chunkSize
        val first = floor((originX + layout.half) / size).toInt()
        val last = floor((originX + SIDE + layout.half) / size).toInt()
        val firstZ = floor((originZ + layout.half) / size).toInt()
        val lastZ = floor((originZ + SIDE + layout.half) / size).toInt()
        for (cz in firstZ..lastZ) for (cx in first..last) {
            if (!layout.isValidChunk(cx, cz)) continue
            val chunk = chunkAt(cx, cz) ?: continue
            piece(chunk, layout)
        }
        return pieces.isNotEmpty()
    }

    private fun piece(chunk: TerrainChunkData, layout: TerrainLayout) {
        val cornerX = layout.chunkCornerX(chunk.cx)
        val cornerZ = layout.chunkCornerZ(chunk.cz)
        val size = layout.chunkSize
        val k0 = range(ceil((cornerX - originX) / STEP - EPS))
        val k1 = range(floor((cornerX + size - originX) / STEP + EPS))
        val l0 = range(ceil((cornerZ - originZ) / STEP - EPS))
        val l1 = range(floor((cornerZ + size - originZ) / STEP + EPS))
        if (k1 <= k0 || l1 <= l0) return
        val w = k1 - k0 + 1
        val h = l1 - l0 + 1
        ensure(vertexCount + w * h, indexCount + (w - 1) * (h - 1) * 6)
        val base = vertexCount
        val spacing = chunk.spacing
        for (l in l0..l1) for (k in k0..k1) {
            val gi = (originX + k * STEP - cornerX) / spacing
            val gj = (originZ + l * STEP - cornerZ) / spacing
            val v = vertexCount++
            grid[v * 3] = gi; grid[v * 3 + 1] = gj; grid[v * 3 + 2] = 0f
            sample(chunk, gi, gj, v)
        }
        val firstIndex = indexCount
        for (l in 0 until h - 1) for (k in 0 until w - 1) {
            val v00 = base + l * w + k
            val v10 = v00 + 1
            val v01 = v00 + w
            val v11 = v01 + 1
            // Counter-clockwise from above, split along the same diagonal as the chunks
            indices[indexCount++] = v00; indices[indexCount++] = v01; indices[indexCount++] = v11
            indices[indexCount++] = v00; indices[indexCount++] = v11; indices[indexCount++] = v10
        }
        pieces += Piece(chunk.cx, chunk.cz, firstIndex, indexCount - firstIndex)
    }

    /** Height on the chunk's LOD 0 triangles, bilinear normal and nearest biome at fractional grid ([gi], [gj]). */
    private fun sample(chunk: TerrainChunkData, gi: Float, gj: Float, v: Int) {
        val q = chunk.chunkQuads
        val ci = floor(gi).toInt().coerceIn(0, q - 1)
        val cj = floor(gj).toInt().coerceIn(0, q - 1)
        val u = (gi - ci).coerceIn(0f, 1f)
        val t = (gj - cj).coerceIn(0f, 1f)
        val h00 = chunk.height(ci, cj)
        val h11 = chunk.height(ci + 1, cj + 1)
        val height = if (u >= t) {
            val h10 = chunk.height(ci + 1, cj); h00 + (h10 - h00) * u + (h11 - h10) * t
        } else {
            val h01 = chunk.height(ci, cj + 1); h00 + (h01 - h00) * t + (h11 - h01) * u
        }
        chunk.normal(ci, cj, n00); chunk.normal(ci + 1, cj, n10); chunk.normal(ci, cj + 1, n01); chunk.normal(ci + 1, cj + 1, n11)
        normal.set(n00).mul((1 - u) * (1 - t)).fma(u * (1 - t), n10).fma((1 - u) * t, n01).fma(u * t, n11)
        val len = sqrt(normal.lengthSquared()).coerceAtLeast(1e-6f)
        val o = v * STREAM_FLOATS
        stream[o] = height; stream[o + 1] = normal.x / len; stream[o + 2] = normal.z / len
        val ids = chunk.biomeIds
        stream[o + 3] = if (ids == null) 0f else {
            val i = gi.roundToInt().coerceIn(0, q); val j = gj.roundToInt().coerceIn(0, q)
            (ids[j * (q + 1) + i].toInt() and 255).toFloat()
        }
    }

    private fun range(v: Float): Int = v.toInt().coerceIn(0, QUADS)

    private fun ensure(vertices: Int, indexCapacity: Int) {
        if (grid.size < vertices * 3) {
            val cap = maxOf(vertices, (grid.size / 3) * 2, VERTICES)
            grid = grid.copyOf(cap * 3); stream = stream.copyOf(cap * STREAM_FLOATS)
        }
        if (indices.size < indexCapacity) indices = indices.copyOf(maxOf(indexCapacity, indices.size * 2, QUADS * QUADS * 6))
    }

    companion object {
        const val QUADS = 128
        const val STEP = 0.25f
        const val SIDE = QUADS * STEP

        /** The patch follows the camera in steps of this many metres (rebuilt only then). */
        const val SNAP = 2f

        /** Over this many metres at its border, the patch's displacement blends to the 1 m chunk's, so they meet. */
        const val BORDER_BLEND = 1f

        /** Surfaces sinking deeper than this get the patch (snow 12 cm, mud 8 cm; sand 4 cm stays shading-only). */
        const val DEEP_SINK = 0.05f

        const val VERTICES = (QUADS + 1) * (QUADS + 1)
        const val STREAM_FLOATS = 4
        private const val EPS = 1e-3f

        /** The patch corner for a camera at terrain-local ([x], [z]): centred on it, snapped to [SNAP]. */
        fun origin(x: Float, z: Float, out: FloatArray = FloatArray(2)): FloatArray {
            out[0] = floor((x - SIDE * 0.5f) / SNAP) * SNAP
            out[1] = floor((z - SIDE * 0.5f) / SNAP) * SNAP
            return out
        }

        /** True when [tile] holds a trail in a deep surface (one with a sink depth above [DEEP_SINK]). */
        fun hasDeepTrail(tile: TrailTile): Boolean {
            for (j in 0 until TrailStore.TILE_TEXELS) for (i in 0 until TrailStore.TILE_TEXELS) {
                val s = tile.surfaceAt(i, j) ?: continue
                if (s.sinkDepth > DEEP_SINK && tile.depthAt(i, j) > 0f) return true
            }
            return false
        }

        /** Whether [store] has deep trails in the square of side [SIDE] at terrain-local ([originX], [originZ]). */
        fun deepTrailsIn(store: TrailStore, originX: Float, originZ: Float, cache: MutableMap<Long, Pair<Long, Boolean>>): Boolean {
            val t0x = floor(originX / TrailStore.TILE_METRES).toInt()
            val t1x = floor((originX + SIDE) / TrailStore.TILE_METRES).toInt()
            val t0z = floor(originZ / TrailStore.TILE_METRES).toInt()
            val t1z = floor((originZ + SIDE) / TrailStore.TILE_METRES).toInt()
            var found = false
            for (tz in t0z..t1z) for (tx in t0x..t1x) {
                val tile = store.tile(tx, tz) ?: continue
                val cached = cache[tile.key]
                val deep = if (cached != null && cached.first == tile.revision) cached.second
                else hasDeepTrail(tile).also { cache[tile.key] = tile.revision to it }
                if (deep) found = true
            }
            if (cache.size > 4096) cache.clear()
            return found
        }
    }
}
