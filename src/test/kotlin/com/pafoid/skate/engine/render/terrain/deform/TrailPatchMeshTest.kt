package com.pafoid.skate.engine.render.terrain.deform

import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.terrain.surface.TrailStampKind
import com.pafoid.skate.engine.terrain.surface.TrailStore
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/** REN-63 (REN-44 §4.3, Q5): the 0.25 m trail patch mesh, split along chunk borders, lies exactly on the terrain. */
class TrailPatchMeshTest {
    private val terrain = TerrainComponent(sizeMetres = 128f, sampleSpacing = 1f, chunkQuads = 16, recipe = TerrainPreset.ROLLING_HILLS.recipe()).apply {
        runtime.ensureBuilt(key(9L), parallel = false)
    }
    private val layout = terrain.runtime.layout!!

    private fun build(x: Float, z: Float) = TrailPatchMesh().apply {
        val o = TrailPatchMesh.origin(x, z)
        assertTrue(build(o[0], o[1], layout) { cx, cz -> terrain.runtime.chunk(cx, cz) })
    }

    /** World (terrain-local) x, y, z of vertex [v] of piece chunk ([cx], [cz]). */
    private fun TrailPatchMesh.position(v: Int, cx: Int, cz: Int): FloatArray {
        val c = terrain.runtime.chunk(cx, cz)!!
        return floatArrayOf(c.cornerX + grid[v * 3] * c.spacing, stream[v * 4], c.cornerZ + grid[v * 3 + 1] * c.spacing)
    }

    @Test
    fun ThePatch_CoversItsSquare_OnePiecePerChunk_At25cm() {
        val m = build(3.3f, -7.9f)
        assertEquals(-14f, m.originX); assertEquals(-24f, m.originZ)
        // 32 m over 16 m chunks, not aligned: 3 x 3 chunks
        assertEquals(9, m.pieces.size)
        val quads = m.pieces.sumOf { it.indexCount } / 6
        assertEquals(TrailPatchMesh.QUADS * TrailPatchMesh.QUADS, quads, "every 25 cm quad of the square, once")
        // Within the §9 budget: 129² vertices plus the rows shared along the two chunk borders on each axis
        assertTrue(m.vertexCount <= (TrailPatchMesh.QUADS + 3) * (TrailPatchMesh.QUADS + 3), "${m.vertexCount} vertices")
        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
        for (p in m.pieces) for (i in p.firstIndex until p.firstIndex + p.indexCount) {
            val x = m.position(m.indices[i], p.cx, p.cz)[0]
            minX = minOf(minX, x); maxX = maxOf(maxX, x)
        }
        assertEquals(m.originX, minX, 1e-4f); assertEquals(m.originX + TrailPatchMesh.SIDE, maxX, 1e-4f)
    }

    @Test
    fun Vertices_LieOnTheChunksLod0Surface_AndMeetAcrossChunkBorders() {
        val m = build(0f, 0f)
        val seen = HashMap<Pair<Float, Float>, Float>()
        for (p in m.pieces) {
            val chunk = terrain.runtime.chunk(p.cx, p.cz)!!
            for (i in p.firstIndex until p.firstIndex + p.indexCount) {
                val v = m.indices[i]
                val (x, y, z) = m.position(v, p.cx, p.cz).let { Triple(it[0], it[1], it[2]) }
                val gi = m.grid[v * 3]; val gj = m.grid[v * 3 + 1]
                if (abs(gi - Math.round(gi)) < 1e-4f && abs(gj - Math.round(gj)) < 1e-4f) {
                    assertEquals(chunk.height(Math.round(gi), Math.round(gj)), y, 1e-4f, "on a sample: its height")
                }
                assertEquals(terrain.runtime.heightField!!.heightAt(x, z), y, 2e-3f, "on the terrain at ($x, $z)")
                val key = x to z
                seen[key]?.let { assertEquals(it, y, 1e-5f, "shared border vertex ($x, $z)") }
                seen[key] = y
            }
        }
    }

    @Test
    fun TheOrigin_FollowsTheCameraIn2mSteps() {
        assertArrayEquals(floatArrayOf(-16f, -16f), TrailPatchMesh.origin(0f, 0f))
        assertArrayEquals(floatArrayOf(-16f, -16f), TrailPatchMesh.origin(1.9f, 1.2f))
        assertArrayEquals(floatArrayOf(-14f, -16f), TrailPatchMesh.origin(2f, 0.5f))
    }

    @Test
    fun MissingChunks_GetNoPiece() {
        val m = TrailPatchMesh()
        val o = TrailPatchMesh.origin(0f, 0f)
        assertTrue(m.build(o[0], o[1], layout) { cx, cz -> if (cx == layout.chunkX(0f)) terrain.runtime.chunk(cx, cz) else null })
        assertTrue(m.pieces.all { it.cx == layout.chunkX(0f) })
        assertFalse(TrailPatchMesh().build(o[0], o[1], layout) { _, _ -> null })
    }

    @Test
    fun OnlyDeepSurfaces_CallForThePatch() {
        val cache = HashMap<Long, Pair<Long, Boolean>>()
        val sand = TrailStore().apply { stamp(1f, 1f, 3f, 1f, 0.15f, 1f, TrailStampKind.WHEEL, 0f) { _, _ -> SurfaceTypes.SAND } }
        assertFalse(TrailPatchMesh.deepTrailsIn(sand, -16f, -16f, cache), "sand (4 cm) stays shading-only")
        val snow = TrailStore().apply { stamp(1f, 1f, 3f, 1f, 0.15f, 1f, TrailStampKind.WHEEL, 0f) { _, _ -> SurfaceTypes.SNOW } }
        assertTrue(TrailPatchMesh.deepTrailsIn(snow, -16f, -16f, HashMap()))
        assertFalse(TrailPatchMesh.deepTrailsIn(snow, 40f, 40f, HashMap()), "not under this square")
        val mud = TrailStore().apply { stamp(1f, 1f, 1f, 1f, 0.2f, 1f, TrailStampKind.FOOT, 0f) { _, _ -> SurfaceTypes.MUD } }
        assertTrue(TrailPatchMesh.deepTrailsIn(mud, -16f, -16f, HashMap()))
    }
}
