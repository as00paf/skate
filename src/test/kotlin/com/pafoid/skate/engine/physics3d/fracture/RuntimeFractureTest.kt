package com.pafoid.skate.engine.physics3d.fracture

import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-29l §13: runtime fracture of closed meshes. */
class RuntimeFractureTest {

    /** A closed surface of unit voxels (faces between filled and empty cells), split per face like exporters do. */
    private fun voxels(cells: Set<Triple<Int, Int, Int>>, size: Float = 1f, material: Int = 0): FractureMesh {
        val positions = ArrayList<Float>()
        val normals = ArrayList<Float>()
        val uvs = ArrayList<Float>()
        val indices = ArrayList<Int>()
        for ((x, y, z) in cells.sortedWith(compareBy({ it.first }, { it.second }, { it.third }))) {
            val cell = intArrayOf(x, y, z)
            for (axis in 0 until 3) for (sign in intArrayOf(-1, 1)) {
                val neighbour = cell.copyOf().also { it[axis] += sign }
                if (Triple(neighbour[0], neighbour[1], neighbour[2]) in cells) continue
                // Tangent axes with b × c = +axis
                val b = (axis + 1) % 3
                val c = (axis + 2) % 3
                val corners = listOf(0 to 0, 1 to 0, 1 to 1, 0 to 1).let { if (sign > 0) it else it.reversed() }
                val first = positions.size / 3
                for ((u, v) in corners) {
                    val p = FloatArray(3)
                    p[axis] = (cell[axis] + if (sign > 0) 1 else 0) * size
                    p[b] = (cell[b] + u) * size
                    p[c] = (cell[c] + v) * size
                    positions += p.toList()
                    val n = FloatArray(3).also { it[axis] = sign.toFloat() }
                    normals += n.toList()
                    uvs += listOf(u.toFloat(), v.toFloat())
                }
                indices += listOf(first, first + 1, first + 2, first, first + 2, first + 3)
            }
        }
        return FractureMesh(positions.toFloatArray(), normals.toFloatArray(), uvs.toFloatArray(), indices.toIntArray(), IntArray(indices.size / 3) { material })
    }

    private fun block(k: Int, size: Float) = voxels((0 until k).flatMap { x -> (0 until k).flatMap { y -> (0 until k).map { z -> Triple(x, y, z) } } }.toSet(), size)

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
            // Cap normals are unit length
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

    @Test
    fun ConcaveShape_CellThatFallsApart_GivesSeparateIslands() {
        // A U: two arms on a base; keeping only y ≥ 1.2 leaves the two arm tops
        val u = voxels(setOf(Triple(0, 0, 0), Triple(1, 0, 0), Triple(2, 0, 0), Triple(0, 1, 0), Triple(2, 1, 0)))
        val work = weldForTest(u)
        val clipped = MeshClipper.clip(work, 0.0, -1.0, 0.0, -1.2, 1e-7, 9)!!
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
    fun Benchmark_TwoThousandTrianglesIntoTwelvePieces() {
        val mesh = block(13, 0.1f) // 2028 triangles
        val request = { seed: Long -> RuntimeFracture.Request(mesh, Vector3f(0.2f, 0.6f, 0.65f), pieces = 12, seed = seed) }
        repeat(10) { RuntimeFracture.fracture(request(it.toLong())) }
        val times = LongArray(40) { i ->
            val start = System.nanoTime()
            val result = pieces(request(100L + i))
            assertTrue(result.pieces.size >= 2)
            System.nanoTime() - start
        }
        times.sort()
        val medianMs = times[times.size / 2] / 1e6
        println("RuntimeFracture benchmark: ${mesh.triangleCount} triangles, 12 sites, median $medianMs ms, best ${times[0] / 1e6} ms (budget 4 ms)")
        // Logged against the budget; the bound only catches a pathological regression on a loaded build host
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
}
