package com.pafoid.skate.engine.render.state

/**
 * [sort] is stable, so equal keys keep submission order (transparent items stay in scene order). Entries are pooled.
 */
class DrawQueue<T : Any> {
    private class Entry<T> {
        var key = 0L
        var item: T? = null
    }

    private val pool = ArrayList<Entry<T>>()
    private val active = ArrayList<Entry<T>>()
    private val byKey = Comparator<Entry<T>> { a, b -> a.key.compareTo(b.key) }

    val size: Int get() = active.size

    fun add(key: Long, item: T) {
        val entry = if (active.size < pool.size) pool[active.size] else Entry<T>().also { pool.add(it) }
        entry.key = key
        entry.item = item
        active.add(entry)
    }

    fun sort() {
        active.sortWith(byKey)
    }

    @Suppress("UNCHECKED_CAST")
    fun itemAt(index: Int): T = active[index].item as T

    fun clear() {
        for (e in active) e.item = null
        active.clear()
    }
}
