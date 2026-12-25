package com.pafoid.skate.engine.assets.loading

import java.util.concurrent.ConcurrentHashMap

/** Frees values through [deleter] on removal. A value cached under several keys is freed only with its last key. */
class ResourceCache<T : Any>(private val deleter: (T) -> Unit) {
    private val map = ConcurrentHashMap<String, T>()

    val values: Collection<T> get() = map.values
    val size: Int get() = map.size
    val keys: Set<String> get() = map.keys.toSet()

    operator fun get(key: String): T? = map[key]

    operator fun set(key: String, value: T) {
        val previous = map.put(key, value)
        if (previous != null && previous !== value) free(previous)
    }

    /**
     * Each value whose key [target] maps to another one is cached under that key instead, then given to [onMoved]. What
     * the new key held before is left to its users, not freed.
     */
    fun moveKeys(target: (String) -> String?, onMoved: (T, String) -> Unit) {
        keys.mapNotNull { key -> target(key)?.let { key to it } }.forEach { (key, next) ->
            map.remove(key)?.let { value ->
                map[next] = value
                onMoved(value, next)
            }
        }
    }

    /** False if the key was not cached. */
    fun unload(key: String): Boolean {
        val removed = map.remove(key) ?: return false
        free(removed)
        return true
    }

    fun clear() {
        val all = map.values.distinctBy { System.identityHashCode(it) }
        map.clear()
        all.forEach(deleter)
    }

    private fun free(value: T) {
        if (map.values.none { it === value }) deleter(value)
    }
}
