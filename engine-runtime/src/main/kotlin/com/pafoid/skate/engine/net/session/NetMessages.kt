package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.net.NetValueCodec

/**
 * One-off named messages, reliable and ordered. A client sends to the host only; the host sends to one player or to
 * everyone, itself included, so the same script runs offline. Messages to the local game are handled at the next step.
 */
class NetMessages internal constructor(private val link: SessionLink, private val players: NetPlayers) {
    private class Local(val from: Int, val name: String, val payload: Any?)

    private val handlers = HashMap<String, MutableList<(from: Int, payload: Any?) -> Unit>>()
    private val local = ArrayDeque<Local>()

    /** [to] is a player id, or null for everyone; a client always sends to the host. False and a log line on misuse. */
    fun send(name: String, payload: Any? = null, to: Int? = null): Boolean {
        val refusal = refusal(name, payload, to)
        if (refusal != null) {
            link.log("message '$name' refused: $refusal")
            return false
        }
        val bytes = SessionCodec.message(players.local.id, name, payload)
        when {
            link.isClient -> link.toHost(SessionEvent.MESSAGE, bytes)
            to == null -> { link.toClients(SessionEvent.MESSAGE, bytes); local += Local(HOST_ID, name, copy(payload)) }
            to == HOST_ID -> local += Local(HOST_ID, name, copy(payload))
            else -> link.toClients(SessionEvent.MESSAGE, bytes, to)
        }
        return true
    }

    private fun refusal(name: String, payload: Any?, to: Int?): String? = when {
        name.isBlank() -> "a message needs a name"
        link.isClient && to != null && to != HOST_ID -> "a client sends to the host only"
        link.isClient && !link.synced -> "not connected"
        !link.isClient && to != null && players[to] == null -> "no player $to"
        else -> NetValueCodec.refusal(payload, MAX_SESSION_PAYLOAD - VALUE_HEADER - name.toByteArray().size)
    }

    fun on(name: String, handler: (from: Int, payload: Any?) -> Unit) {
        handlers.getOrPut(name) { ArrayList() } += handler
    }

    fun off(name: String) {
        handlers.remove(name)
    }

    internal fun receive(from: Int, name: String, payload: Any?) {
        handlers[name]?.toList()?.forEach { it(from, payload) }
    }

    internal fun dispatchLocal() {
        repeat(local.size) { local.removeFirst().let { receive(it.from, it.name, it.payload) } }
    }

    internal fun reset() = local.clear()

    /** The local game gets what a remote player would: its own copy, with the codec's types. */
    private fun copy(payload: Any?): Any? = NetValueCodec.decode(NetValueCodec.encode(payload))
}
