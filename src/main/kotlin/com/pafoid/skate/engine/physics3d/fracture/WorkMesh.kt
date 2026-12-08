package com.pafoid.skate.engine.physics3d.fracture

/** Growable double array (no boxing). */
internal class DoubleList(capacity: Int = 64) {
    var data = DoubleArray(capacity)
        private set
    var size = 0
        private set

    fun add(v: Double) {
        if (size == data.size) data = data.copyOf(data.size * 2)
        data[size++] = v
    }

    operator fun get(i: Int) = data[i]
}

/** Growable int array (no boxing). */
internal class IntList(capacity: Int = 64) {
    var data = IntArray(capacity)
        private set
    var size = 0
        private set

    fun add(v: Int) {
        if (size == data.size) data = data.copyOf(data.size * 2)
        data[size++] = v
    }

    operator fun get(i: Int) = data[i]
    fun toArray(): IntArray = data.copyOf(size)
}

/** Growable boolean array. */
internal class BoolList(capacity: Int = 64) {
    private var data = BooleanArray(capacity)
    var size = 0
        private set

    fun add(v: Boolean) {
        if (size == data.size) data = data.copyOf(data.size * 2)
        data[size++] = v
    }

    operator fun get(i: Int) = data[i]
}

/**
 * The mesh runtime fracture works on: welded positions (topology), and per triangle corner a normal and a UV (which
 * stay split at seams). Triangles are counter-clockwise seen from outside.
 */
internal class WorkMesh(
    /** Corner attributes shared by every mesh of one fracture (append-only), [ATTRS] doubles per corner. */
    val pool: DoubleList,
    triangles: Int = 64,
) {
    /** x, y, z per position id. */
    val pos = DoubleList(triangles * 2 + 16)

    /** Three position ids per triangle. */
    val tris = IntList(triangles * 3 + 16)

    /** Corner index into [pool] per triangle corner (nx, ny, nz, u, v), three per triangle. */
    val corners = IntList(triangles * 3 + 16)

    /** Material slot per triangle. */
    val mats = IntList(triangles + 16)

    val posCount: Int get() = pos.size / 3
    val triCount: Int get() = tris.size / 3

    fun addPos(x: Double, y: Double, z: Double): Int {
        pos.add(x); pos.add(y); pos.add(z)
        return posCount - 1
    }

    /** Adds a corner to [pool]; returns its index. */
    fun addCorner(nx: Double, ny: Double, nz: Double, u: Double, v: Double): Int {
        pool.add(nx); pool.add(ny); pool.add(nz); pool.add(u); pool.add(v)
        return pool.size / ATTRS - 1
    }

    fun attr(corner: Int, k: Int) = pool[corner * ATTRS + k]

    fun x(i: Int) = pos[i * 3]
    fun y(i: Int) = pos[i * 3 + 1]
    fun z(i: Int) = pos[i * 3 + 2]

    companion object {
        const val ATTRS = 5
    }
}

internal fun edgeKey(a: Int, b: Int): Long = (a.toLong() shl 32) or b.toLong()

/** True when every directed edge appears once and its reverse once: a closed, consistently wound surface. */
internal fun WorkMesh.isClosed(): Boolean {
    if (triCount == 0) return false
    val edges = LongArray(triCount * 3)
    for (t in 0 until triCount) {
        for (k in 0 until 3) {
            val a = tris[t * 3 + k]
            val b = tris[t * 3 + (k + 1) % 3]
            if (a == b) return false
            edges[t * 3 + k] = edgeKey(a, b)
        }
    }
    edges.sort()
    for (i in 1 until edges.size) if (edges[i] == edges[i - 1]) return false
    for (e in edges) {
        val reverse = edgeKey((e and 0xffffffffL).toInt(), (e ushr 32).toInt())
        if (edges.binarySearch(reverse) < 0) return false
    }
    return true
}

/** Signed volume and centroid (x, y, z) of a closed surface, from tetrahedra to its first position. */
internal fun WorkMesh.volumeAndCentroid(): DoubleArray {
    val rx = x(0)
    val ry = y(0)
    val rz = z(0)
    var v6 = 0.0
    var cx = 0.0
    var cy = 0.0
    var cz = 0.0
    for (t in 0 until triCount) {
        val a = tris[t * 3]
        val b = tris[t * 3 + 1]
        val c = tris[t * 3 + 2]
        val ax = x(a) - rx; val ay = y(a) - ry; val az = z(a) - rz
        val bx = x(b) - rx; val by = y(b) - ry; val bz = z(b) - rz
        val qx = x(c) - rx; val qy = y(c) - ry; val qz = z(c) - rz
        val v = ax * (by * qz - bz * qy) - ay * (bx * qz - bz * qx) + az * (bx * qy - by * qx)
        v6 += v
        cx += v * (ax + bx + qx)
        cy += v * (ay + by + qy)
        cz += v * (az + bz + qz)
    }
    if (v6 == 0.0) return doubleArrayOf(0.0, rx, ry, rz)
    return doubleArrayOf(v6 / 6.0, rx + cx / (4.0 * v6), ry + cy / (4.0 * v6), rz + cz / (4.0 * v6))
}

/** The triangles of each connected part (sharing edges or vertices), as separate compact meshes, in order. */
internal fun WorkMesh.islands(): List<WorkMesh> {
    val parent = IntArray(posCount) { it }
    fun find(i: Int): Int {
        var r = i
        while (parent[r] != r) r = parent[r]
        var n = i
        while (parent[n] != r) { val next = parent[n]; parent[n] = r; n = next }
        return r
    }
    fun union(i: Int, j: Int) {
        val a = find(i)
        val b = find(j)
        if (a < b) parent[b] = a else if (b < a) parent[a] = b
    }
    for (t in 0 until triCount) {
        union(tris[t * 3], tris[t * 3 + 1])
        union(tris[t * 3], tris[t * 3 + 2])
    }
    val islandOfRoot = IntArray(posCount) { -1 }
    val result = ArrayList<WorkMesh>()
    // A position belongs to one island only, so one remap serves them all
    val remap = IntArray(posCount) { -1 }
    for (t in 0 until triCount) {
        val root = find(tris[t * 3])
        if (islandOfRoot[root] < 0) {
            islandOfRoot[root] = result.size
            result += WorkMesh(pool, triCount)
        }
        val mesh = result[islandOfRoot[root]]
        for (k in 0 until 3) {
            val p = tris[t * 3 + k]
            if (remap[p] < 0) remap[p] = mesh.addPos(x(p), y(p), z(p))
            mesh.tris.add(remap[p])
        }
        for (k in 0 until 3) mesh.corners.add(corners[t * 3 + k])
        mesh.mats.add(mats[t])
    }
    return result
}

/**
 * This mesh with positions closer than [quantum] merged (each rounded to float first, the precision pieces are output
 * in, so welding the output again finds the same points) and the triangles that collapse dropped.
 */
internal fun WorkMesh.welded(quantum: Double): WorkMesh {
    val out = WorkMesh(pool, triCount)
    val ids = HashMap<PosKey, Int>(posCount * 2)
    val map = IntArray(posCount) { i ->
        val fx = x(i).toFloat(); val fy = y(i).toFloat(); val fz = z(i).toFloat()
        val key = PosKey(Math.round(fx / quantum), Math.round(fy / quantum), Math.round(fz / quantum))
        ids.getOrPut(key) { out.addPos(fx.toDouble(), fy.toDouble(), fz.toDouble()) }
    }
    for (t in 0 until triCount) {
        val a = map[tris[t * 3]]
        val b = map[tris[t * 3 + 1]]
        val c = map[tris[t * 3 + 2]]
        if (a == b || b == c || a == c) continue
        out.tris.add(a); out.tris.add(b); out.tris.add(c)
        for (k in 0 until 3) out.corners.add(corners[t * 3 + k])
        out.mats.add(mats[t])
    }
    return out
}

/** Open-addressing long → int map (no boxing); lookups only, never iterated, so its order never matters. */
internal class LongIntMap(expected: Int = 16) {
    private var keys = LongArray(capacityFor(expected))
    private var values = IntArray(keys.size)
    private var used = BooleanArray(keys.size)
    private var size = 0

    /** The value for [key], or -1. */
    fun get(key: Long): Int {
        var i = slot(key, keys.size)
        while (used[i]) {
            if (keys[i] == key) return values[i]
            i = (i + 1) and (keys.size - 1)
        }
        return -1
    }

    fun put(key: Long, value: Int) {
        if ((size + 1) * 2 > keys.size) grow()
        var i = slot(key, keys.size)
        while (used[i]) {
            if (keys[i] == key) { values[i] = value; return }
            i = (i + 1) and (keys.size - 1)
        }
        used[i] = true; keys[i] = key; values[i] = value; size++
    }

    private fun grow() {
        val oldKeys = keys; val oldValues = values; val oldUsed = used
        keys = LongArray(oldKeys.size * 2); values = IntArray(keys.size); used = BooleanArray(keys.size); size = 0
        for (i in oldKeys.indices) if (oldUsed[i]) put(oldKeys[i], oldValues[i])
    }

    private companion object {
        fun capacityFor(expected: Int): Int {
            var c = 16
            while (c < expected * 2) c *= 2
            return c
        }

        fun slot(key: Long, size: Int): Int = ((key * -0x61c8864680b583ebL) ushr 32).toInt() and (size - 1)
    }
}

/** Quantized position, the welding key. */
internal data class PosKey(val x: Long, val y: Long, val z: Long)
