package com.pafoid.skate.engine.physics3d.fracture

import org.joml.Vector3f

/** Test meshes and a hash of a fixed set of fractures, to check that speed work leaves the output bit for bit the same. */
internal object RuntimeFractureReference {
    /** A closed surface of voxels (faces between filled and empty cells), split per face like exporters do. */
    fun voxels(cells: Set<Triple<Int, Int, Int>>, size: Float = 1f, material: Int = 0): FractureMesh {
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

    /**
     * 29l's two-pass weld, the reference for `MeshClipper.weldedResult`: positions rounded to float and merged within
     * [quantum], in id order, then the triangles that collapse dropped.
     */
    fun welded(mesh: WorkMesh, quantum: Double): WorkMesh {
        val out = WorkMesh(mesh.pool, mesh.triCount)
        val ids = PosMap(mesh.posCount)
        val map = IntArray(mesh.posCount) { i ->
            val fx = mesh.x(i).toFloat(); val fy = mesh.y(i).toFloat(); val fz = mesh.z(i).toFloat()
            val existing = ids.getOrPut(Math.round(fx / quantum), Math.round(fy / quantum), Math.round(fz / quantum), out.posCount)
            if (existing >= 0) existing else out.addPos(fx.toDouble(), fy.toDouble(), fz.toDouble())
        }
        for (t in 0 until mesh.triCount) {
            val a = map[mesh.tris[t * 3]]
            val b = map[mesh.tris[t * 3 + 1]]
            val c = map[mesh.tris[t * 3 + 2]]
            if (a == b || b == c || a == c) continue
            out.tris.add(a, b, c)
            for (k in 0 until 3) out.corners.add(mesh.corners[t * 3 + k])
            out.mats.add(mesh.mats[t])
        }
        return out
    }

    fun block(k: Int, size: Float) = voxels((0 until k).flatMap { x -> (0 until k).flatMap { y -> (0 until k).map { z -> Triple(x, y, z) } } }.toSet(), size)

    /** FNV-1a over every piece of a fixed set of fractures (convex, concave, anchored, many sites). */
    fun hash(): Long {
        val u = voxels(setOf(Triple(0, 0, 0), Triple(1, 0, 0), Triple(2, 0, 0), Triple(0, 1, 0), Triple(2, 1, 0), Triple(1, 0, 1)), 0.4f)
        val requests = buildList {
            for (seed in 0L until 8L) add(RuntimeFracture.Request(block(13, 0.1f), Vector3f(0.2f, 0.6f, 0.65f), pieces = 12, seed = 100L + seed))
            add(RuntimeFracture.Request(block(4, 0.5f), Vector3f(0f, 0f, 0f), pieces = 12, seed = 3L))
            add(RuntimeFracture.Request(block(3, 0.5f), Vector3f(0.3f, 1.2f, 0.7f), pieces = 32, seed = 11L, interiorMaterial = 2))
            add(RuntimeFracture.Request(voxels(setOf(Triple(0, 0, 0)), 2f), Vector3f(1f, 2f, 1f), pieces = 6, seed = 5L, anchor = Vector3f(1f, 0.2f, 1f)))
            for (seed in 0L until 4L) add(RuntimeFracture.Request(u, Vector3f(0.5f, 0.6f, 0.2f), pieces = 9, seed = seed))
        }
        var h = -0x340d631b7bdddcdbL
        fun mix(v: Int) { h = (h xor (v.toLong() and 0xffffffffL)) * 0x100000001b3L }
        for (request in requests) {
            when (val result = RuntimeFracture.fracture(request)) {
                is RuntimeFracture.Result.Rejected -> mix(-1 - result.reason.ordinal)
                is RuntimeFracture.Result.Pieces -> {
                    mix(result.pieces.size); mix(result.dustPieces); mix(result.dustVolume.toRawBits()); mix(result.totalVolume.toRawBits())
                    for (piece in result.pieces) {
                        val m = piece.mesh
                        m.positions.forEach { mix(it.toRawBits()) }
                        m.normals.forEach { mix(it.toRawBits()) }
                        m.uvs.forEach { mix(it.toRawBits()) }
                        m.indices.forEach { mix(it) }
                        m.materials.forEach { mix(it) }
                        mix(piece.center.x.toRawBits()); mix(piece.center.y.toRawBits()); mix(piece.center.z.toRawBits())
                        mix(piece.volume.toRawBits())
                        piece.hull.forEach { mix(it.x.toRawBits()); mix(it.y.toRawBits()); mix(it.z.toRawBits()) }
                        mix(if (piece.isBase) 1 else 0)
                    }
                }
            }
        }
        return h
    }
}
