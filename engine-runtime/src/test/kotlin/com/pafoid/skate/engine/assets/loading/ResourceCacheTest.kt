package com.pafoid.skate.engine.assets.loading

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ResourceCacheTest {
    private val freed = mutableListOf<String>()
    private val cache = ResourceCache<String> { freed += it }

    @Test
    fun ResourceCache_UnloadFreesOnceAndRemoves() {
        cache["a"] = "A"
        assertTrue(cache.unload("a"))
        assertFalse(cache.unload("a"))
        assertNull(cache["a"])
        assertEquals(listOf("A"), freed)
    }

    @Test
    fun ResourceCache_SharedInstanceFreedWithLastKey() {
        val shared = String(charArrayOf('d'))
        cache["x"] = shared
        cache["y"] = shared
        cache.unload("x")
        assertTrue(freed.isEmpty())
        cache.unload("y")
        assertEquals(1, freed.size)
    }

    @Test
    fun ResourceCache_ReplacingValueFreesPrevious() {
        cache["k"] = "old"
        cache["k"] = "new"
        assertEquals(listOf("old"), freed)
    }

    @Test
    fun ResourceCache_ClearFreesEachDistinctInstanceOnce() {
        val shared = String(charArrayOf('s'))
        cache["a"] = shared
        cache["b"] = shared
        cache["c"] = "C"
        cache.clear()
        assertEquals(2, freed.size)
        assertEquals(0, cache.size)
    }

    @Test
    fun ResourceCache_MovedKey_KeepsTheValue_AndFreesNothing() {
        cache["old/a"] = "A"
        cache["new/a"] = "stale"
        cache["b"] = "B"
        val moved = mutableListOf<Pair<String, String>>()

        cache.moveKeys({ key -> key.takeIf { it.startsWith("old/") }?.replace("old/", "new/") }) { value, key ->
            moved += value to key
        }

        assertEquals(setOf("new/a", "b"), cache.keys)
        assertEquals("A", cache["new/a"])
        assertEquals(listOf("A" to "new/a"), moved)
        assertTrue(freed.isEmpty())
    }
}
