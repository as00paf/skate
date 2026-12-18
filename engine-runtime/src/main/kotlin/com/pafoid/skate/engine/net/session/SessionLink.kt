package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.net.MAX_MESSAGE_PAYLOAD
import com.pafoid.skate.engine.net.ReplicationClient
import com.pafoid.skate.engine.net.ReplicationServer

/** What the session parts share: the live replication endpoint (none offline), the log and the event sink. */
internal class SessionLink(val log: (String) -> Unit, val emit: (name: String, data: Map<String, Any?>) -> Unit) {
    var server: ReplicationServer? = null
    var client: ReplicationClient? = null

    /** True after the host sent this client everything it needs (players, shared state, scene). */
    var synced = false

    /** Clients never decide; offline the local game is its own host. */
    val isClient: Boolean get() = client != null

    val connected: Boolean get() = client == null || synced

    fun toClients(type: Int, payload: ByteArray, to: Int? = null) {
        server?.sendEvent(type, payload, to)
    }

    fun toHost(type: Int, payload: ByteArray): Boolean = synced && client?.sendEvent(type, payload) == true

    /** False (and a log line) when [payload] would not fit one network message. */
    fun fits(payload: ByteArray, what: String): Boolean {
        if (payload.size <= MAX_SESSION_PAYLOAD) return true
        log("$what refused: ${payload.size} bytes, more than $MAX_SESSION_PAYLOAD")
        return false
    }
}

/** Message type and event type take the rest of [MAX_MESSAGE_PAYLOAD]. */
const val MAX_SESSION_PAYLOAD = MAX_MESSAGE_PAYLOAD - 8
