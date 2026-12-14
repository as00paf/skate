package com.pafoid.skate.engine.assets.cooked

import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException

/**
 * Cooked output for the life of the process, so exporting again only cooks what changed. Least recently used
 * entries go first once the cache holds more than [maxBytes].
 */
class CookCache<V : Any>(private val maxBytes: Long, private val weight: (V) -> Long) {
    private val entries = LinkedHashMap<String, V>(16, 0.75f, true)
    private var size = 0L

    /** Lookups answered from the cache, and cooks run for a key; for tests and export timing. */
    var hits = 0L
        @Synchronized get
        private set
    var misses = 0L
        @Synchronized get
        private set

    /** Cooks running now, so a second caller for the same key waits for the first instead of cooking it again. */
    private val inFlight = HashMap<String, CompletableFuture<V?>>()

    /**
     * A null [key] always cooks. A null result is not kept. Concurrent calls for one key cook once: the others wait
     * and count as hits.
     */
    fun getOrCook(key: String?, cook: () -> V?): V? {
        if (key == null) return cook()
        val pending = CompletableFuture<V?>()
        val running = synchronized(this) {
            entries[key]?.let { hits++; return it }
            inFlight[key]?.also { hits++ } ?: run { misses++; inFlight[key] = pending; null }
        }
        if (running != null) {
            return try {
                running.join()
            } catch (e: CompletionException) {
                throw e.cause ?: e
            }
        }
        val cooked = try {
            cook()
        } catch (e: Throwable) {
            synchronized(this) { inFlight.remove(key) }
            pending.completeExceptionally(e)
            throw e
        }
        if (cooked == null) {
            synchronized(this) { inFlight.remove(key) }
            pending.complete(null)
            return null
        }
        synchronized(this) {
            inFlight.remove(key)
            entries.put(key, cooked)?.let { size -= weight(it) }
            size += weight(cooked)
            val oldest = entries.entries.iterator()
            while (size > maxBytes && oldest.hasNext()) {
                val entry = oldest.next()
                if (entry.key == key) continue
                size -= weight(entry.value)
                oldest.remove()
            }
        }
        pending.complete(cooked)
        return cooked
    }

    @Synchronized
    fun clear() {
        entries.clear()
        size = 0
    }

    val count: Int @Synchronized get() = entries.size

    companion object {
        /**
         * The source's content and the [settings] that change the cooked bytes, and nothing else: a new GUID or other
         * `.meta` bookkeeping still hits. Null when the source cannot be read.
         */
        fun contentKey(kind: String, source: File, settings: Map<String, String> = emptyMap()): String? = runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            source.inputStream().use { input ->
                val buffer = ByteArray(1 shl 16)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
            digest.update(0)
            settings.toSortedMap().forEach { (k, v) -> digest.update("$k=$v\n".toByteArray(Charsets.UTF_8)) }
            "$kind:" + digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }
}
