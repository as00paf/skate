package com.pafoid.skate.engine.assets.cooked

import com.pafoid.skate.engine.assets.meta.AssetMeta
import java.io.File
import java.security.MessageDigest

/**
 * Cooked output for the life of the process, so exporting again only cooks what changed. Least recently used
 * entries go first once the cache holds more than [maxBytes].
 */
class CookCache<V : Any>(private val maxBytes: Long, private val weight: (V) -> Long) {
    private val entries = LinkedHashMap<String, V>(16, 0.75f, true)
    private var size = 0L

    /** A null [key] always cooks. A null result is not kept. */
    fun getOrCook(key: String?, cook: () -> V?): V? {
        if (key == null) return cook()
        synchronized(this) { entries[key]?.let { return it } }
        val cooked = cook() ?: return null
        synchronized(this) {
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
        return cooked
    }

    @Synchronized
    fun clear() {
        entries.clear()
        size = 0
    }

    val count: Int @Synchronized get() = entries.size

    companion object {
        /** The source's content and its `.meta` import settings; null when the source cannot be read. */
        fun contentKey(kind: String, source: File): String? = runCatching {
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
            AssetMeta.sidecarOf(source).takeIf { it.isFile }?.let { digest.update(it.readBytes()) }
            "$kind:" + digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }
}
