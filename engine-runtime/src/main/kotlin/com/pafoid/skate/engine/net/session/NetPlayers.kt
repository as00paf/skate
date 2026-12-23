package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.net.NetValueCodec

/**
 * The players in join order. Offline it holds only the local player, who is the host. A player's ready flag and data
 * are written by that player: a client sends them to the host, which relays them to everyone.
 */
class NetPlayers internal constructor(private val link: SessionLink) {
    private val roster = LinkedHashMap<Int, NetPlayer>()
    private var localId = HOST_ID
    private var offlineName = ""

    /** Join order: the host, then clients by id (ids are handed out in join order). */
    val all: List<NetPlayer> get() = roster.values.sortedBy { it.id }

    val local: NetPlayer
        get() = roster[localId] ?: NetPlayer(localId, offlineName, true, !link.isClient, 0, false, emptyMap())

    operator fun get(id: Int): NetPlayer? = roster[id]

    fun setReady(ready: Boolean) {
        val me = local
        if (me.ready == ready) return
        update(me.copy(ready = ready))
        link.toHost(SessionEvent.SET_READY, SessionCodec.int(if (ready) 1 else 0))
    }

    /** Sets a key of the local player's data; false (and a log line) when the value cannot be sent. */
    fun setData(key: String, value: Any?): Boolean {
        val me = local
        val edited = withData(me, key, value)
        if (edited != null && edited != me) {
            update(edited)
            link.toHost(SessionEvent.SET_DATA, SessionCodec.keyValue(key, value))
        }
        return edited != null
    }

    /** [p] with [key] set (null removes it), or null and a log line when the player would no longer fit a message. */
    internal fun withData(p: NetPlayer, key: String, value: Any?): NetPlayer? {
        val refusal = NetValueCodec.refusal(value)
        val edited = p.copy(data = if (value == null) p.data - key else p.data + (key to value))
        if (refusal != null) link.log("player data '$key' refused: $refusal")
        return edited.takeIf { refusal == null && link.fits(SessionCodec.player(it), "player data '$key'") }
    }

    internal fun reset(localId: Int, name: String) {
        roster.clear()
        this.localId = localId
        offlineName = name
        roster[localId] = NetPlayer(localId, name, true, localId == HOST_ID, 0, false, emptyMap())
    }

    internal fun renameLocal(name: String) {
        offlineName = name
        roster[localId] = local.copy(name = name)
    }

    /** A client before the host's player list arrived: its own entry carries over what it set while joining. */
    internal fun startJoin(localId: Int) {
        val me = local
        roster.clear()
        this.localId = localId
        roster[localId] = me.copy(id = localId, isHost = false)
    }

    /** Stores [p] as received, without relaying it. */
    internal fun store(p: NetPlayer) {
        roster[p.id] = p
    }

    /** Stores [p], relays it to the clients (host) and raises [PLAYER_CHANGED] when it changed. */
    internal fun update(p: NetPlayer) {
        if (roster[p.id] == p) return
        roster[p.id] = p
        link.toClients(SessionEvent.PLAYER_INFO, SessionCodec.player(p))
        link.emit(PLAYER_CHANGED, mapOf("id" to p.id))
    }

    internal fun remove(id: Int, reason: String) {
        if (roster.remove(id) == null) return
        link.toClients(SessionEvent.PLAYER_LEFT, SessionCodec.left(id, reason))
        link.emit(PLAYER_LEFT, mapOf("id" to id, "reason" to reason))
    }

    internal fun setPings(pings: Map<Int, Int>) {
        for ((id, ms) in pings) roster[id]?.let { roster[id] = it.copy(pingMs = ms) }
    }
}
