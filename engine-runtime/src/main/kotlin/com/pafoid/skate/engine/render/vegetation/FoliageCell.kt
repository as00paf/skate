package com.pafoid.skate.engine.render.vegetation

import com.pafoid.skate.engine.render.instancing.InstancePacking

/**
 * Per layer, [InstancePacking] records (tint −1..1, random 0..1, wind phase 0..1, LOD fade) and each instance's uniform
 * scale, plus the world box of the instance roots (the renderer pads it by the type's size).
 */
class FoliageCell(val cx: Int, val cz: Int, layerCount: Int) {

    class Layer {
        var count = 0
            private set
        var data = FloatArray(InstancePacking.FLOATS * 16)
            private set
        var scales = FloatArray(16)
            private set

        /** Returns its offset in [data]. */
        fun append(scale: Float): Int {
            if (count == scales.size) {
                scales = scales.copyOf(count * 2)
                data = data.copyOf(count * 2 * InstancePacking.FLOATS)
            }
            scales[count] = scale
            return count++ * InstancePacking.FLOATS
        }

        fun x(i: Int) = data[i * InstancePacking.FLOATS + 3]
        fun y(i: Int) = data[i * InstancePacking.FLOATS + 7]
        fun z(i: Int) = data[i * InstancePacking.FLOATS + 11]
        fun random(i: Int) = data[i * InstancePacking.FLOATS + 13]
    }

    val layers = Array(layerCount) { Layer() }

    var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE

    val instanceCount: Int get() = layers.sumOf { it.count }
    val isEmpty: Boolean get() = layers.all { it.count == 0 }

    fun include(x: Float, y: Float, z: Float) {
        if (x < minX) minX = x; if (y < minY) minY = y; if (z < minZ) minZ = z
        if (x > maxX) maxX = x; if (y > maxY) maxY = y; if (z > maxZ) maxZ = z
    }
}

/**
 * Not serialized. FoliageSystem rebuilds them when the placement inputs ([key]) change; [version] tells the renderer to
 * rebuild its batches.
 */
class FoliageRuntime {
    /** Null: not built yet. */
    var key: Any? = null
        internal set
    var cells: List<FoliageCell> = emptyList()
        internal set
    var version = 0
        internal set

    /** Budgeted over frames; the old [cells] keep drawing until done. */
    internal var pendingKey: Any? = null
    internal var pending: ArrayDeque<Pair<Int, Int>> = ArrayDeque()
    internal var building: MutableList<FoliageCell> = ArrayList()

    /** `MESH` rebakes wait until the inputs stop changing: the latest inputs and when they last changed (seconds). */
    internal var candidateKey: Any? = null
    internal var candidateSince = 0f

    /** Bake again now, ignoring the cache and the delay. */
    var rebakeRequested = false

    /** Warned once. */
    internal var warnedCache = false

    val instanceCount: Int get() = cells.sumOf { it.instanceCount }

    fun publish(key: Any?, cells: List<FoliageCell>) {
        this.key = key
        this.cells = cells
        version++
    }

    fun clear() {
        key = null; pendingKey = null; candidateKey = null
        pending.clear(); building = ArrayList()
        if (cells.isNotEmpty()) { cells = emptyList(); version++ }
    }
}
