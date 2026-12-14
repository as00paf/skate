package com.pafoid.skate.engine.assets.cooked

import com.pafoid.skate.engine.assets.meta.AssetMeta
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class CookCacheTest {
    @TempDir
    lateinit var dir: File

    private val cache = CookCache<ByteArray>(10) { it.size.toLong() }

    @Test
    fun SameKey_CooksOnce() {
        var cooks = 0
        repeat(3) { assertEquals(1, cache.getOrCook("a") { cooks++; ByteArray(1) }!!.size) }
        assertEquals(1, cooks)
    }

    @Test
    fun NullKey_AndNullResult_AreNotKept() {
        var cooks = 0
        repeat(2) { cache.getOrCook(null) { cooks++; ByteArray(1) } }
        repeat(2) { assertNull(cache.getOrCook("broken") { cooks++; null }) }
        assertEquals(4, cooks)
        assertEquals(0, cache.count)
    }

    @Test
    fun PastTheLimit_TheLeastRecentlyUsedGoFirst() {
        cache.getOrCook("a") { ByteArray(4) }
        cache.getOrCook("b") { ByteArray(4) }
        cache.getOrCook("a") { error("cached") }
        cache.getOrCook("c") { ByteArray(4) }
        assertEquals(2, cache.count)
        var cooks = 0
        cache.getOrCook("a") { cooks++; ByteArray(4) }
        assertEquals(0, cooks, "a was used after b")
        cache.getOrCook("b") { cooks++; ByteArray(4) }
        assertEquals(1, cooks, "b was dropped")
    }

    @Test
    fun HitsAndMisses_AreCounted() {
        cache.getOrCook("a") { ByteArray(1) }
        cache.getOrCook("a") { ByteArray(1) }
        cache.getOrCook(null) { ByteArray(1) }
        assertEquals(1, cache.hits)
        assertEquals(1, cache.misses)
    }

    @Test
    fun AnEntryBiggerThanTheLimit_IsStillReturned() {
        assertEquals(20, cache.getOrCook("big") { ByteArray(20) }!!.size)
    }

    @Test
    fun ContentKey_FollowsTheBytesAndTheImportSettings_NotTheTimestamp() {
        val file = File(dir, "a.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val first = CookCache.contentKey("texture", file)
        file.setLastModified(file.lastModified() - 60_000)
        assertEquals(first, CookCache.contentKey("texture", file))
        assertNotEquals(first, CookCache.contentKey("font", file))

        AssetMeta.sidecarOf(file).writeText("{\"guid\":\"anything\"}")
        assertEquals(first, CookCache.contentKey("texture", file), "the .meta file itself is not part of the key")
        val withSettings = CookCache.contentKey("texture", file, mapOf("texture.srgb" to "true"))
        assertNotEquals(first, withSettings)
        assertEquals(withSettings, CookCache.contentKey("texture", file, linkedMapOf("texture.srgb" to "true")))
        assertEquals(
            CookCache.contentKey("texture", file, linkedMapOf("a" to "1", "b" to "2")),
            CookCache.contentKey("texture", file, linkedMapOf("b" to "2", "a" to "1")),
            "settings order does not matter",
        )

        file.writeBytes(byteArrayOf(1, 2, 4))
        assertNotEquals(withSettings, CookCache.contentKey("texture", file))
        assertNull(CookCache.contentKey("texture", File(dir, "gone.png")))
    }
}
