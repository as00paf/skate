package com.pafoid.skate.engine.assets.cooked

import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class CookCacheTest {
    @TempDir
    lateinit var dir: File

    private val cache = CookCache<ByteArray>(10) { it.size.toLong() }

    @Test
    fun SameKey_CooksOnce() {
        var cooks = 0
        repeat(3) { assertEquals(1, cache.getOrCook("a") { cooks++; ByteArray(1) }.orFail().size) }
        assertEquals(1, cooks)
    }

    @Test
    fun ConcurrentCallsForOneKey_CookOnce_AndTheOthersCountAsHits() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val cooks = AtomicInteger()
        val pool = Executors.newFixedThreadPool(4)
        try {
            val first = pool.submit<ByteArray?> {
                cache.getOrCook("a") { cooks.incrementAndGet(); started.countDown(); release.await(); ByteArray(2) }
            }
            started.await()
            val others = (0 until 3).map { pool.submit<ByteArray?> { cache.getOrCook("a") { cooks.incrementAndGet(); ByteArray(2) } } }
            while (cache.hits < 3) Thread.onSpinWait()
            release.countDown()
            (others + first).forEach { assertEquals(2, it.get(5, TimeUnit.SECONDS).orFail().size) }
        } finally {
            pool.shutdownNow()
        }
        assertEquals(1, cooks.get())
        assertEquals(1, cache.misses)
        assertEquals(3, cache.hits)
    }

    @Test
    fun AFailedCook_ReachesTheWaiters_AndIsNotKept() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val first = pool.submit<ByteArray?> { cache.getOrCook("a") { started.countDown(); release.await(); error("boom") } }
            started.await()
            val waiter = pool.submit<ByteArray?> { cache.getOrCook("a") { ByteArray(1) } }
            while (cache.hits < 1) Thread.onSpinWait()
            release.countDown()
            listOf(first, waiter).forEach { f ->
                val e = assertThrows(ExecutionException::class.java) { f.get(5, TimeUnit.SECONDS) }
                assertEquals("boom", e.cause.orFail().message)
            }
        } finally {
            pool.shutdownNow()
        }
        assertEquals(1, cache.getOrCook("a") { ByteArray(1) }.orFail().size)
        assertEquals(1, cache.count)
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
        assertEquals(20, cache.getOrCook("big") { ByteArray(20) }.orFail().size)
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
