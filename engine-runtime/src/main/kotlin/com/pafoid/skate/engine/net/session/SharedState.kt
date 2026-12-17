package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.net.NetReader
import com.pafoid.skate.engine.net.NetValueCodec

/**
 * Match state the host writes and everyone reads. A client's writes are refused and logged. Each key the host changed
 * is sent once per step; a player who joins later gets every key. [entries], [keys] and [values] are copies: write
 * through [put], [remove] and [clear], and assign a new list or map instead of changing one in place.
 */
@Suppress("TooManyFunctions") // MutableMap's members
class SharedState internal constructor(private val link: SessionLink) : MutableMap<String, Any?> {
    private val map = LinkedHashMap<String, Any?>()
    private val dirty = LinkedHashSet<String>()

    override val size: Int get() = map.size
    override val entries: MutableSet<MutableMap.MutableEntry<String, Any?>> get() = LinkedHashMap(map).entries
    override val keys: MutableSet<String> get() = LinkedHashSet(map.keys)
    override val values: MutableCollection<Any?> get() = ArrayList(map.values)

    override fun isEmpty(): Boolean = map.isEmpty()
    override fun containsKey(key: String): Boolean = key in map
    override fun containsValue(value: Any?): Boolean = map.containsValue(value)
    override operator fun get(key: String): Any? = map[key]

    override fun put(key: String, value: Any?): Any? {
        val old = map[key]
        if ((key !in map || old != value) && accepts(key, value)) {
            map[key] = value
            dirty += key
        }
        return old
    }

    override fun remove(key: String): Any? {
        if (key in map && accepts(key, null)) dirty += key else return map[key]
        return map.remove(key)
    }

    override fun putAll(from: Map<out String, Any?>) = from.forEach { (k, v) -> put(k, v) }

    override fun clear() = map.keys.toList().forEach(::remove)

    /** Sends the keys changed since the last flush and raises their change events. */
    internal fun flush() {
        if (dirty.isEmpty()) return
        val changed = dirty.toList()
        dirty.clear()
        for (key in changed) {
            link.toClients(SessionEvent.SHARED_SET, SessionCodec.shared(key, key in map, map[key]))
            link.emit(SHARED_CHANGED, mapOf("key" to key))
        }
    }

    internal fun sendAllTo(clientId: Int) {
        map.forEach { (k, v) -> link.toClients(SessionEvent.SHARED_SET, SessionCodec.shared(k, true, v), clientId) }
    }

    internal fun receive(r: NetReader) {
        val key = r.readString()
        val present = r.readBool()
        val value = NetValueCodec.read(r)
        if (present == (key in map) && map[key] == value) return
        if (present) map[key] = value else map.remove(key)
        link.emit(SHARED_CHANGED, mapOf("key" to key))
    }

    internal fun reset() {
        map.clear()
        dirty.clear()
    }

    private fun accepts(key: String, value: Any?): Boolean {
        val refusal = if (link.isClient) {
            "only the host writes shared state"
        } else {
            NetValueCodec.refusal(value, MAX_SESSION_PAYLOAD - VALUE_HEADER - key.toByteArray().size)
        }
        refusal?.let { link.log("shared '$key' refused: $it") }
        return refusal == null
    }

    override fun equals(other: Any?): Boolean = other is Map<*, *> && map == other
    override fun hashCode(): Int = map.hashCode()
    override fun toString(): String = map.toString()
}
