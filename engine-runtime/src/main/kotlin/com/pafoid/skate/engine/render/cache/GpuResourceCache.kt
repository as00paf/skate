package com.pafoid.skate.engine.render.cache

/**
 * Ref-counted, GL-free (creation and destruction are injected). Released entries stay cached ("idle") so a later
 * [acquire] is a hit; past [maxIdle] idle entries the least recently released are disposed. GL thread only.
 */
class GpuResourceCache<K : Any, V : Any>(
    val name: String,
    private val dispose: (V) -> Unit,
    private val maxIdle: Int = DEFAULT_MAX_IDLE,
) {
    private class Entry<V>(val value: V, var refCount: Int)

    private val entries = HashMap<K, Entry<V>>()

    /** First element is the least recently released. */
    private val idle = LinkedHashSet<K>()

    var hits = 0L
        private set
    var misses = 0L
        private set

    val size: Int get() = entries.size
    val idleCount: Int get() = idle.size

    fun acquire(key: K, create: () -> V): V {
        val existing = entries[key]
        if (existing != null) {
            hits++
            existing.refCount++
            idle.remove(key)
            return existing.value
        }
        misses++
        val entry = Entry(create(), 1)
        entries[key] = entry
        return entry.value
    }

    fun peek(key: K): V? = entries[key]?.value

    fun refCount(key: K): Int = entries[key]?.refCount ?: 0

    /** False when the key is unknown or already fully released. */
    fun release(key: K): Boolean {
        val entry = entries[key] ?: return false
        if (entry.refCount == 0) return false
        entry.refCount--
        if (entry.refCount == 0) {
            idle.add(key)
            evictIdle(maxIdle)
        }
        return true
    }

    /** Returns the number evicted. */
    fun evictIdle(keep: Int = 0): Int {
        var evicted = 0
        while (idle.size > keep) {
            val key = idle.first()
            idle.remove(key)
            entries.remove(key)?.let { dispose(it.value) }
            evicted++
        }
        return evicted
    }

    /** Regardless of ref counts. */
    fun disposeAll() {
        val all = entries.values.map { it.value }
        entries.clear()
        idle.clear()
        var failure: Throwable? = null
        for (value in all) {
            try {
                dispose(value)
            } catch (t: Throwable) {
                if (failure == null) failure = t else failure.addSuppressed(t)
            }
        }
        failure?.let { throw it }
    }

    companion object {
        const val DEFAULT_MAX_IDLE = 64
    }
}
