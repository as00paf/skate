package com.pafoid.skate.engine.render.water

import com.pafoid.skate.engine.render.water.OceanMeshBuilder.HALF
import com.pafoid.skate.engine.render.water.OceanMeshBuilder.HOLE
import com.pafoid.skate.engine.render.water.OceanMeshBuilder.QUADS
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.random.Random

/** REN-39 (REN-29 §6.7): the ocean clipmap meshes and ring placement. */
class OceanMeshBuilderTest {
    @Test
    fun patch_IsTheFullGrid_SplitInQuadrants() {
        val p = OceanMeshBuilder.patch()
        assertEquals((QUADS + 1) * (QUADS + 1), p.vertexCount)
        assertEquals(QUADS * QUADS * 6, p.indices.size)
        for (q in 0 until 4) assertEquals(QUADS * QUADS * 6 / 4, p.quadrantCount[q])
        assertEquals(p.indices.size, p.quadrantFirst[3] + p.quadrantCount[3])
        // Quadrant 3 (+x+z) only uses vertices with x, z >= 0
        for (k in p.quadrantFirst[3] until p.quadrantFirst[3] + p.quadrantCount[3]) {
            val v = p.indices[k]
            assertTrue(p.vertices[v * 3] >= 0f && p.vertices[v * 3 + 2] >= 0f)
        }
        assertEquals(-HALF.toFloat(), p.vertices.filterIndexed { i, _ -> i % 3 == 0 }.min())
    }

    @Test
    fun ring_HasAHoleOneQuadInsideTheInnerRing() {
        val r = OceanMeshBuilder.ring()
        assertEquals((QUADS * QUADS - (2 * HOLE) * (2 * HOLE)) * 6, r.indices.size)
        for (t in 0 until r.indices.size / 3) {
            val xs = (0 until 3).map { r.vertices[r.indices[t * 3 + it] * 3] }
            val zs = (0 until 3).map { r.vertices[r.indices[t * 3 + it] * 3 + 2] }
            val inside = xs.all { abs(it) <= HOLE } && zs.all { abs(it) <= HOLE }
            assertTrue(!inside, "triangle $t in the hole")
        }
    }

    @Test
    fun place_RingsDouble_SnapToTwiceTheirQuad_AndAlwaysOverlap() {
        val rnd = Random(39)
        val out = OceanMeshBuilder.Placement()
        repeat(500) {
            val cx = rnd.nextFloat() * 20000f - 10000f; val cz = rnd.nextFloat() * 20000f - 10000f
            OceanMeshBuilder.place(cx, 2f, cz, 0f, 0.5f, out)
            assertEquals(OceanMeshBuilder.RINGS, out.count, "near the sea every ring draws")
            assertTrue(out.rings[0].patch && (1 until out.count).none { out.rings[it].patch })
            for (r in 0 until out.count) {
                val ring = out.rings[r]
                assertEquals(0.5f * (1 shl r), ring.quadSize)
                assertEquals(0f, ring.originX % (2f * ring.quadSize), 1e-3f)
                assertTrue(abs(ring.originX - cx) <= 2f * ring.quadSize && abs(ring.originZ - cz) <= 2f * ring.quadSize)
                if (r == 0) continue
                // The hole of ring r lies inside ring r − 1, with room to spare
                val inner = out.rings[r - 1]
                val hole = HOLE * ring.quadSize
                assertTrue(ring.originX - hole >= inner.originX - inner.halfExtent - 1e-3f)
                assertTrue(ring.originX + hole <= inner.originX + inner.halfExtent + 1e-3f)
                assertTrue(ring.originZ - hole >= inner.originZ - inner.halfExtent - 1e-3f)
                assertTrue(ring.originZ + hole <= inner.originZ + inner.halfExtent + 1e-3f)
                // ...and the inner ring has fully geomorphed where they overlap (the hole's edge and beyond)
                for (s in listOf(-1f, 1f)) {
                    assertEquals(1f, OceanMeshBuilder.morph(inner, cx, cz, ring.originX + s * hole, cz), 1e-4f)
                    assertEquals(1f, OceanMeshBuilder.morph(inner, cx, cz, cx, ring.originZ + s * hole), 1e-4f)
                }
                // REN-84: ...while ring r has not morphed at all there, so both draw the same vertices (no crack)
                for (s in listOf(-1f, 1f)) {
                    var x = ring.originX + s * hole
                    while (abs(x - inner.originX) <= inner.halfExtent + 1e-3f) {
                        assertEquals(0f, OceanMeshBuilder.morph(ring, cx, cz, x, cz), "ring $r at x $x")
                        x += s * ring.quadSize
                    }
                    var z = ring.originZ + s * hole
                    while (abs(z - inner.originZ) <= inner.halfExtent + 1e-3f) {
                        assertEquals(0f, OceanMeshBuilder.morph(ring, cx, cz, cx, z), "ring $r at z $z")
                        z += s * ring.quadSize
                    }
                }
            }
            assertEquals(0f, OceanMeshBuilder.morph(out.rings[0], cx, cz, cx + 3f, cz), "no morph near the camera")
            assertEquals(out.last.halfExtent - out.last.quadSize, out.skirtInner)
        }
    }

    @Test
    fun place_HighCameras_SkipTinyRings_ButKeepTheOuterOne() {
        val out = OceanMeshBuilder.Placement()
        OceanMeshBuilder.place(0f, 400f, 0f, 0f, 0.5f, out) // quads under 2 m skipped
        assertEquals(listOf(2f, 4f, 8f, 16f, 32f, 64f), (0 until out.count).map { out.rings[it].quadSize })
        assertTrue(out.rings[0].patch, "the first ring drawn is the full patch")
        OceanMeshBuilder.place(0f, 1e6f, 0f, 0f, 0.5f, out)
        assertEquals(1, out.count)
        assertEquals(64f, out.rings[0].quadSize)
        assertTrue(out.rings[0].patch)
        OceanMeshBuilder.place(0f, -10f, 0f, 0f, 0.5f, out)
        assertEquals(OceanMeshBuilder.RINGS, out.count, "under water: the height counts from below too")
    }

    @Test
    fun morph_TheOceanVertexShaderUsesTheSameWindow() {
        val glsl = checkNotNull(javaClass.getResource("/shaders/water.glsl")).readText()
        val formula = "/ (32.0 * q) - ${OceanMeshBuilder.MORPH_START}) / ${OceanMeshBuilder.MORPH_RANGE}, 0.0, 1.0)"
        assertTrue(formula in glsl, "water.glsl morphs with $formula")
    }

    @Test
    fun skirt_IsAFlatAnnulus() {
        val s = OceanMeshBuilder.skirt()
        assertEquals(8, s.vertexCount)
        assertEquals(24, s.indices.size)
        assertEquals(4, (0 until 8).count { s.vertices[it * 3 + 1] == OceanMeshBuilder.SKIRT_OUTER })
    }
}
