package com.pafoid.skate.engine.physics3d.fracture

import com.pafoid.skate.engine.ecs.systems.RuntimeBreaker
import com.pafoid.skate.engine.physics3d.destruction.RuntimeBreakMath
import com.pafoid.skate.engine.physics3d.destruction.RuntimeBreakMathTest
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class RuntimeFractureTest {

    private fun voxels(cells: Set<Triple<Int, Int, Int>>, size: Float = 1f) = RuntimeFractureReference.voxels(cells, size)

    private fun block(k: Int, size: Float) = RuntimeFractureReference.block(k, size)

    /** A 2 m cube as one voxel. */
    private val cube = voxels(setOf(Triple(0, 0, 0)), size = 2f)

    private fun pieces(request: RuntimeFracture.Request): RuntimeFracture.Result.Pieces =
        RuntimeFracture.fracture(request) as RuntimeFracture.Result.Pieces

    @Test
    fun TwoSites_CutTheCubeIntoTwoClosedPiecesWithCaps() {
        val result = pieces(RuntimeFracture.Request(cube, Vector3f(0.5f, 1f, 1f), pieces = 2, seed = 7L, interiorMaterial = 3))

        assertEquals(2, result.pieces.size)
        assertEquals(8f, result.totalVolume, 1e-4f)
        assertEquals(8f, result.pieces.sumOf { it.volume.toDouble() }.toFloat(), 8f * 0.001f)
        for (piece in result.pieces) {
            assertTrue(RuntimeFracture.isWatertight(piece.mesh), "closed piece")
            assertTrue(piece.mesh.materials.contains(3), "the cut face uses the interior material")
            assertTrue(piece.mesh.materials.contains(0), "the outside keeps its material")
            assertTrue(piece.hull.size in 4..RuntimeFracture.MAX_HULL_POINTS)
            for (t in 0 until piece.mesh.triangleCount) if (piece.mesh.materials[t] == 3) {
                val v = piece.mesh.indices[t * 3]
                val n = Vector3f(piece.mesh.normals[v * 3], piece.mesh.normals[v * 3 + 1], piece.mesh.normals[v * 3 + 2])
                assertEquals(1f, n.length(), 1e-4f)
            }
        }
    }

    @Test
    fun TwelveSites_AtMostTwelveWatertightPiecesThatAddUpToTheCube() {
        val result = pieces(RuntimeFracture.Request(cube, Vector3f(2f, 1.5f, 1f), pieces = 12, seed = 42L))

        assertTrue(result.pieces.size in 2..12, "${result.pieces.size} pieces")
        result.pieces.forEachIndexed { i, p -> assertEquals(null, RuntimeFracture.watertightProblem(p.mesh), "piece $i") }
        val sum = result.pieces.sumOf { it.volume.toDouble() } + result.dustVolume
        assertEquals(8.0, sum, 8.0 * 0.001)
    }

    @Test
    fun SmallPiecesNearTheImpact_LargeOnesFarFromIt() {
        val result = pieces(RuntimeFracture.Request(block(4, 0.5f), Vector3f(0f, 0f, 0f), pieces = 12, seed = 3L))
        val impact = Vector3f()
        val near = result.pieces.filter { it.center.distance(impact) < 0.8f }
        val far = result.pieces.filter { it.center.distance(impact) >= 1.2f }

        assertTrue(near.isNotEmpty() && far.isNotEmpty(), "pieces on both sides")
        assertTrue(near.map { it.volume }.average() < far.map { it.volume }.average())
    }

    @Test
    fun SameInput_GivesIdenticalPieces_AndAnotherSeedDoesNot() {
        val request = { seed: Long -> RuntimeFracture.Request(block(3, 0.5f), Vector3f(0.3f, 1.2f, 0.7f), pieces = 10, seed = seed) }
        val a = pieces(request(11L)).pieces
        val b = pieces(request(11L)).pieces
        val c = pieces(request(12L)).pieces

        assertEquals(a.size, b.size)
        a.zip(b).forEach { (p, q) ->
            assertTrue(p.mesh.contentEquals(q.mesh))
            assertEquals(p.center, q.center)
            assertEquals(p.volume.toRawBits(), q.volume.toRawBits())
            assertEquals(p.hull, q.hull)
        }
        assertFalse(a.size == c.size && a.zip(c).all { (p, q) -> p.mesh.contentEquals(q.mesh) }, "a new seed cuts differently")
    }

    @Test
    fun UnsuitableMeshes_AreRejected() {
        val open = FractureMesh(cube.positions, cube.normals, cube.uvs, cube.indices.copyOf(30), IntArray(10))
        val empty = FractureMesh(FloatArray(0), FloatArray(0), FloatArray(0), IntArray(0), IntArray(0))
        val big = block(19, 0.1f) // 6 × 19² × 2 = 4332 triangles

        assertEquals(RuntimeFracture.Rejection.NOT_WATERTIGHT, (RuntimeFracture.fracture(RuntimeFracture.Request(open, Vector3f(), 4, 1L)) as RuntimeFracture.Result.Rejected).reason)
        assertEquals(RuntimeFracture.Rejection.EMPTY, (RuntimeFracture.fracture(RuntimeFracture.Request(empty, Vector3f(), 4, 1L)) as RuntimeFracture.Result.Rejected).reason)
        assertEquals(RuntimeFracture.Rejection.TOO_MANY_TRIANGLES, (RuntimeFracture.fracture(RuntimeFracture.Request(big, Vector3f(), 4, 1L)) as RuntimeFracture.Result.Rejected).reason)
        assertFalse(RuntimeFracture.isWatertight(open))
        assertTrue(RuntimeFracture.isWatertight(cube))
    }

    @ParameterizedTest
    @CsvSource(
        "-8814742691073330236, 3, 521801440476068482",
        "-6672099988337940668, 2, -6125567543972185662",
        "4268426416161591044, 2, 888179953943506306",
    )
    fun PieceCutAgain_KeepsItsVolume_WhenWeldingCollapsesASliver(crateSeed: Long, index: Int, pieceSeed: Long) {
        val crate = RuntimeBreakMathTest.centred(block(4, 0.25f))
        val piece = pieces(RuntimeFracture.Request(crate, Vector3f(0.525f, 0.025f, 0.025f), pieces = 4, seed = crateSeed)).pieces[index]
        val recentred = RuntimeBreaker.recentred(piece.mesh, piece.center)

        val again = pieces(RuntimeFracture.Request(recentred, Vector3f(0.025f), pieces = 2, seed = pieceSeed))

        assertEquals(2, again.pieces.size)
        assertEquals(piece.volume, again.pieces.map { it.volume }.sum(), piece.volume * 0.001f)
        again.pieces.forEach { assertEquals(null, RuntimeFracture.watertightProblem(it.mesh)) }
    }

    @Test
    fun ConcaveShape_CellThatFallsApart_GivesSeparateIslands() {
        val u = voxels(setOf(Triple(0, 0, 0), Triple(1, 0, 0), Triple(2, 0, 0), Triple(0, 1, 0), Triple(2, 1, 0)))
        val work = weldForTest(u)
        val clipper = MeshClipper(work.pool)
        clipper.begin(work)
        assertEquals(MeshClipper.Outcome.CUT, clipper.clip(0.0, -1.0, 0.0, -1.2, 1e-7, 9))
        val clipped = clipper.result()
        val islands = clipped.islands()

        assertEquals(2, islands.size)
        islands.forEach { island ->
            assertTrue(island.isClosed())
            assertEquals(0.8, island.volumeAndCentroid()[0], 1e-6)
        }
    }

    @Test
    fun AnchorSite_ItsPieceIsTheBase() {
        val anchor = Vector3f(1f, 0.2f, 1f)
        val result = pieces(RuntimeFracture.Request(cube, Vector3f(1f, 2f, 1f), pieces = 6, seed = 5L, anchor = anchor))
        val base = result.pieces.filter { it.isBase }

        assertEquals(1, base.size)
        assertTrue(base.single().center.y < 1f, "the base is on the anchor's side: ${base.single().center}")
    }

    @Test
    fun AnotherFractureInBetween_OrAnotherThread_GivesTheSamePieces() {
        val request = RuntimeFracture.Request(block(3, 0.5f), Vector3f(0.3f, 1.2f, 0.7f), pieces = 10, seed = 11L)
        val first = pieces(request).pieces
        pieces(RuntimeFracture.Request(block(6, 0.25f), Vector3f(1f, 1f, 0f), pieces = 32, seed = 2L))
        val again = pieces(request).pieces
        var elsewhere: List<RuntimeFracture.Piece> = emptyList()
        Thread { elsewhere = pieces(request).pieces }.apply { start(); join() }

        for (other in listOf(again, elsewhere)) {
            assertEquals(first.size, other.size)
            first.zip(other).forEach { (p, q) -> assertTrue(p.mesh.contentEquals(q.mesh)); assertEquals(p.hull, q.hull) }
        }
    }

    @Test
    fun WeldedResult_IsTheResultWelded() {
        val work = weldForTest(block(4, 0.25f))
        val clipper = MeshClipper(work.pool)
        clipper.begin(work)
        clipper.clip(1.0, 0.0, 0.0, 0.6, 1e-7, 5)
        clipper.clip(0.0, 0.6, 0.8, 0.5, 1e-7, 5)
        clipper.clip(0.0, -1.0, 0.0, -0.3, 1e-7, 5)
        val reference = RuntimeFractureReference.welded(clipper.result(), 1e-5)
        val fused = clipper.weldedResult(1e-5)

        assertTrue(fused.isClosed())
        assertEquals(reference.posCount, fused.posCount)
        for (i in 0 until reference.pos.size) assertEquals(reference.pos[i].toRawBits(), fused.pos[i].toRawBits())
        assertTrue(reference.tris.toArray().contentEquals(fused.tris.toArray()))
        assertTrue(reference.corners.toArray().contentEquals(fused.corners.toArray()))
        assertTrue(reference.mats.toArray().contentEquals(fused.mats.toArray()))
    }

    @Test
    fun LongIntMap_ClearForgetsEverything_AndGrowingKeepsEntries() {
        val map = LongIntMap(4)
        for (k in 1L..100L) assertEquals(-1, map.putIfAbsent(k * 7919L, k.toInt()))
        for (k in 1L..100L) assertEquals(k.toInt(), map.get(k * 7919L), "kept through growth")
        assertEquals(5, map.putIfAbsent(5L * 7919L, 99), "present: the stored value, unchanged")
        map.clear()
        for (k in 1L..100L) assertEquals(-1, map.get(k * 7919L))
        map.put(3L, 4)
        assertEquals(4, map.get(3L))
    }

    @Test
    fun Output_IsBitForBitTheSameAsSlice29l() {
        assertEquals(-4356288957192119947L, RuntimeFractureReference.hash())
    }

    @Test
    fun Benchmark_TwoThousandTrianglesIntoTwelvePieces() {
        val mesh = block(13, 0.1f) // 2028 triangles
        val request = { seed: Long -> RuntimeFracture.Request(mesh, Vector3f(0.2f, 0.6f, 0.65f), pieces = 12, seed = seed) }
        repeat(100) { RuntimeFracture.fracture(request(it.toLong())) }
        val times = LongArray(40) { i ->
            val start = System.nanoTime()
            val result = pieces(request(100L + i))
            assertTrue(result.pieces.size >= 2)
            System.nanoTime() - start
        }
        times.sort()
        val medianMs = times[times.size / 2] / 1e6
        println("RuntimeFracture benchmark: ${mesh.triangleCount} triangles, 12 sites, median $medianMs ms, best ${times[0] / 1e6} ms (budget 4 ms)")
        assertTrue(medianMs < 250.0, "median $medianMs ms")
    }

    private fun weldForTest(mesh: FractureMesh): WorkMesh {
        val work = WorkMesh(DoubleList())
        val ids = HashMap<Triple<Float, Float, Float>, Int>()
        val map = IntArray(mesh.vertexCount) { v ->
            val p = mesh.positions
            ids.getOrPut(Triple(p[v * 3], p[v * 3 + 1], p[v * 3 + 2])) { work.addPos(p[v * 3].toDouble(), p[v * 3 + 1].toDouble(), p[v * 3 + 2].toDouble()) }
        }
        for (t in 0 until mesh.triangleCount) {
            for (k in 0 until 3) {
                val v = mesh.indices[t * 3 + k]
                work.tris.add(map[v])
                work.corners.add(
                    work.addCorner(mesh.normals[v * 3].toDouble(), mesh.normals[v * 3 + 1].toDouble(), mesh.normals[v * 3 + 2].toDouble(), mesh.uvs[v * 2].toDouble(), mesh.uvs[v * 2 + 1].toDouble()),
                )
            }
            work.mats.add(mesh.materials[t])
        }
        return work
    }
    /**
     * A site placed next to the anchor leaves the anchor's cell a sliver under the dust share; it is still the base
     * (the remains), not dust. This seed did that on the 1 m crate of `RuntimeBreakTest`, supported along −X.
     */
    @Test
    fun TheBase_IsKept_EvenWhenItsCellIsUnderTheDustShare() {
        val crate = RuntimeBreakMathTest.centred(block(4, 0.25f))
        val impact = Vector3f(0.5f, 0f, 0f)
        val anchor = RuntimeBreakMath.anchor(crate.positions, impact, Vector3f(-1f, 0f, 0f))
        val result = pieces(RuntimeFracture.Request(crate, impact, pieces = 10, seed = 7059959260370150410L, anchor = anchor))

        val base = result.pieces.single { it.isBase }
        assertTrue(base.volume < result.totalVolume * RuntimeFracture.DUST_VOLUME_SHARE, "a sliver: ${base.volume}")
        assertTrue(base.center.x < impact.x, "on the support's side of the impact: ${base.center}")
        assertTrue(RuntimeFracture.isWatertight(base.mesh))
    }
}

/** True when every array matches [other]'s bit for bit (determinism checks). */
private fun FractureMesh.contentEquals(other: FractureMesh): Boolean =
    positions.contentEquals(other.positions) && normals.contentEquals(other.normals) && uvs.contentEquals(other.uvs) &&
        indices.contentEquals(other.indices) && materials.contentEquals(other.materials)
