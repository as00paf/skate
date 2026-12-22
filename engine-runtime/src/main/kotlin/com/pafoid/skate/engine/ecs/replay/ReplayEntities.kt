package com.pafoid.skate.engine.ecs.replay

import com.pafoid.skate.engine.ecs.GameObject

/**
 * Entities a replay has seen, keyed by [GameObject.guid]: a stable index per entity shared by every [ReplayTrack].
 * It grows only when a new entity appears, never per frame. In replay mode an entry may point at a stand-in that
 * [LifecycleTrack] spawned for an entity that no longer exists.
 */
class ReplayEntities(initialCapacity: Int = 256) {
    private val index = HashMap<String, Int>(initialCapacity * 2)
    private var guids = arrayOfNulls<String>(initialCapacity)
    private var objects = arrayOfNulls<GameObject>(initialCapacity)

    var count = 0
        private set

    /** Length of the per-entity arrays; tracks size their own per-entity arrays to it. */
    val capacity: Int get() = guids.size

    /** Index of [go], registering it on first sight. A new object with a known GUID replaces the old reference. */
    fun indexOf(go: GameObject): Int {
        val known = index[go.guid]
        if (known != null) {
            if (objects[known] !== go) objects[known] = go
            return known
        }
        if (count == guids.size) grow()
        val i = count++
        guids[i] = go.guid
        objects[i] = go
        index[go.guid] = i
        return i
    }

    /** Index of [guid], or -1. */
    fun find(guid: String): Int = index[guid] ?: -1

    fun guidAt(i: Int): String = guids[i].orEmpty()

    fun objectAt(i: Int): GameObject? = objects[i]

    internal fun setObject(i: Int, go: GameObject?) {
        objects[i] = go
    }

    /** Approximate bytes held: the arrays and the GUID index. */
    val memoryBytes: Long get() = capacity.toLong() * (2 * REF_BYTES) + count.toLong() * INDEX_ENTRY_BYTES

    fun clear() {
        index.clear()
        guids.fill(null)
        objects.fill(null)
        count = 0
    }

    private fun grow() {
        val size = guids.size * 2
        guids = guids.copyOf(size)
        objects = objects.copyOf(size)
    }
}

private const val REF_BYTES = 8L
private const val INDEX_ENTRY_BYTES = 48L
