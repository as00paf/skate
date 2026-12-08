package com.pafoid.skate.engine.physics3d.fracture

import com.pafoid.skate.engine.physics3d.LongSet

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

    fun add(a: Double, b: Double, c: Double) {
        if (size + 3 > data.size) data = data.copyOf(maxOf(data.size * 2, size + 3))
        val d = data
        d[size] = a; d[size + 1] = b; d[size + 2] = c
        size += 3
    }

    fun add(a: Double, b: Double, c: Double, e: Double, f: Double) {
        if (size + 5 > data.size) data = data.copyOf(maxOf(data.size * 2, size + 5))
        val d = data
        d[size] = a; d[size + 1] = b; d[size + 2] = c; d[size + 3] = e; d[size + 4] = f
        size += 5
    }

    operator fun get(i: Int) = data[i]

    fun clear() { size = 0 }

    /** Keeps the first [newSize] values. */
    fun truncate(newSize: Int) {
        require(newSize in 0..size)
        size = newSize
    }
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

    fun add(a: Int, b: Int, c: Int) {
        if (size + 3 > data.size) data = data.copyOf(maxOf(data.size * 2, size + 3))
        val d = data
        d[size] = a; d[size + 1] = b; d[size + 2] = c
        size += 3
    }

    operator fun get(i: Int) = data[i]
    fun toArray(): IntArray = data.copyOf(size)
    fun clear() { size = 0 }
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
        pos.add(x, y, z)
        return posCount - 1
    }

    /** Adds a corner to [pool]; returns its index. */
    fun addCorner(nx: Double, ny: Double, nz: Double, u: Double, v: Double): Int {
        pool.add(nx, ny, nz, u, v)
        return pool.size / ATTRS - 1
    }

    fun attr(corner: Int, k: Int) = pool[corner * ATTRS + k]

    /** Empties the mesh for reuse (the clipper's buffers). */
    fun clear() {
        pos.clear(); tris.clear(); corners.clear(); mats.clear()
    }

    fun x(i: Int) = pos[i * 3]
    fun y(i: Int) = pos[i * 3 + 1]
    fun z(i: Int) = pos[i * 3 + 2]

    companion object {
        const val ATTRS = 5
    }
}

/** The smallest power of two at least twice [count] (an open-addressing table for that many keys). */
internal fun tableSize(count: Int): Int {
    var c = 16
    while (c < count * 2) c *= 2
    return c
}

internal fun edgeKey(a: Int, b: Int): Long = (a.toLong() shl 32) or b.toLong()

/** True when every directed edge appears once and its reverse once: a closed, consistently wound surface. */
internal fun WorkMesh.isClosed(): Boolean {
    if (triCount == 0) return false
    val edges = LongSet(tableSize(triCount * 3))
    val t3 = tris.data
    for (i in 0 until triCount * 3) {
        val a = t3[i]
        val b = t3[if (i % 3 == 2) i - 2 else i + 1]
        if (a == b || !edges.add(edgeKey(a, b))) return false
    }
    for (i in 0 until triCount * 3) {
        if (!edges.contains(edgeKey(t3[if (i % 3 == 2) i - 2 else i + 1], t3[i]))) return false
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
    // One island already numbered in first-use order with every point used: this mesh is its own only island
    var single = true
    var nextNew = 0
    val root0 = if (triCount > 0) find(tris[0]) else -1
    for (i in 0 until triCount * 3) {
        val p = tris[i]
        if (p == nextNew) nextNew++ else if (p > nextNew) { single = false; break }
        if (find(p) != root0) { single = false; break }
    }
    if (single && nextNew == posCount && triCount > 0) return listOf(this)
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
 * Open-addressing long → int map (no boxing); lookups only, never iterated, so its order never matters. Clearing is
 * free (each entry carries the clear count it was written in), so one map serves every clip of a fracture.
 */
internal class LongIntMap(expected: Int = 16) {
    private var keys = LongArray(capacityFor(expected))
    private var values = IntArray(keys.size)
    private var written = IntArray(keys.size)
    private var epoch = 1
    private var size = 0

    /** Removes every entry, keeping the table. */
    fun clear() {
        if (++epoch == Int.MAX_VALUE) {
            written.fill(0)
            epoch = 1
        }
        size = 0
    }

    /** The value for [key], or -1. */
    fun get(key: Long): Int {
        var i = slot(key, keys.size)
        while (written[i] == epoch) {
            if (keys[i] == key) return values[i]
            i = (i + 1) and (keys.size - 1)
        }
        return -1
    }

    /** The value for [key] if present; else stores [value] for it and returns -1 (one probe for both). */
    fun putIfAbsent(key: Long, value: Int): Int {
        if ((size + 1) * 2 > keys.size) grow()
        var i = slot(key, keys.size)
        while (written[i] == epoch) {
            if (keys[i] == key) return values[i]
            i = (i + 1) and (keys.size - 1)
        }
        written[i] = epoch; keys[i] = key; values[i] = value; size++
        return -1
    }

    fun put(key: Long, value: Int) {
        if ((size + 1) * 2 > keys.size) grow()
        var i = slot(key, keys.size)
        while (written[i] == epoch) {
            if (keys[i] == key) { values[i] = value; return }
            i = (i + 1) and (keys.size - 1)
        }
        written[i] = epoch; keys[i] = key; values[i] = value; size++
    }

    private fun grow() {
        val oldKeys = keys; val oldValues = values; val oldWritten = written
        keys = LongArray(oldKeys.size * 2); values = IntArray(keys.size); written = IntArray(keys.size); size = 0
        for (i in oldKeys.indices) if (oldWritten[i] == epoch) put(oldKeys[i], oldValues[i])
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

/**
 * Open-addressing map from a quantized position (three longs) to a position id, the welding table: lookups and
 * inserts only, never iterated, so its order never matters.
 */
internal class PosMap(expected: Int) {
    private var keys = LongArray(capacityFor(expected) * 3)
    private var values = IntArray(keys.size / 3) { -1 }
    private var size = 0

    /** Empties the map, with room for [expected] keys (reused per cell). */
    fun reset(expected: Int) {
        val capacity = capacityFor(expected)
        if (capacity > values.size) {
            keys = LongArray(capacity * 3); values = IntArray(capacity) { -1 }
        } else if (size > 0) {
            values.fill(-1)
        }
        size = 0
    }

    /** The id stored for (x, y, z), or -1 after storing [id] for it. */
    fun getOrPut(x: Long, y: Long, z: Long, id: Int): Int {
        if ((size + 1) * 2 > values.size) grow()
        val mask = values.size - 1
        var i = slot(x, y, z) and mask
        while (values[i] >= 0) {
            if (keys[i * 3] == x && keys[i * 3 + 1] == y && keys[i * 3 + 2] == z) return values[i]
            i = (i + 1) and mask
        }
        keys[i * 3] = x; keys[i * 3 + 1] = y; keys[i * 3 + 2] = z; values[i] = id; size++
        return -1
    }

    private fun grow() {
        val oldKeys = keys; val oldValues = values
        keys = LongArray(oldKeys.size * 2); values = IntArray(oldValues.size * 2) { -1 }; size = 0
        for (i in oldValues.indices) if (oldValues[i] >= 0) getOrPut(oldKeys[i * 3], oldKeys[i * 3 + 1], oldKeys[i * 3 + 2], oldValues[i])
    }

    private companion object {
        fun capacityFor(expected: Int): Int {
            var c = 16
            while (c < expected * 2) c *= 2
            return c
        }

        fun slot(x: Long, y: Long, z: Long): Int {
            val h = (x * -0x61c8864680b583ebL + y) * -0x61c8864680b583ebL + z
            return ((h * -0x61c8864680b583ebL) ushr 32).toInt()
        }
    }
}
