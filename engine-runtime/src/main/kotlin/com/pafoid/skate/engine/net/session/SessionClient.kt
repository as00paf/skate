package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.net.HostEndpoint
import com.pafoid.skate.engine.net.JoinMessages
import com.pafoid.skate.engine.net.NetCause
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetFailure
import com.pafoid.skate.engine.net.NetReader
import com.pafoid.skate.engine.net.NetValueCodec
import com.pafoid.skate.engine.net.ReplicationClient
import com.pafoid.skate.engine.net.ReplicationClient.State
import com.pafoid.skate.engine.net.Transport

/**
 * A client's side of a session. It tries [candidates] in order (a join code may give several addresses) and moves
 * to the next one when the host does not answer.
 */
internal class SessionClient(
    private val parts: SessionParts,
    private val config: NetConfig,
    private val name: String,
    private val candidates: List<HostEndpoint>,
    /** The reason when no candidate answers. */
    private val unreachable: String,
    private val transport: (HostEndpoint) -> Transport,
) {
    sealed interface Outcome {
        object Pending : Outcome
        object Joined : Outcome
        data class Failed(val failure: NetFailure) : Outcome
        data class Disconnected(val failure: NetFailure) : Outcome
    }

    private var index = -1
    private var client: ReplicationClient? = null

    val endpoint: HostEndpoint? get() = candidates.getOrNull(index)

    fun start() = next()

    fun step(nowMs: Long): Outcome {
        val c = client ?: return notReached()
        val wasSynced = parts.link.synced
        c.poll(nowMs)
        parts.step(nowMs)
        parts.inputs.sample()
        return when {
            c.state == State.REJECTED && !wasSynced && c.failure?.cause == NetCause.HOST_UNREACHABLE -> next()
            c.state == State.REJECTED && !wasSynced ->
                Outcome.Failed(c.failure ?: NetFailure(NetCause.REFUSED, "refused"))
            c.state == State.DISCONNECTED || c.state == State.REJECTED ->
                Outcome.Disconnected(ended(c.failure))
            !wasSynced && parts.link.synced -> Outcome.Joined
            else -> Outcome.Pending
        }
    }

    fun frame(dt: Float) {
        client?.update(dt)
        parts.inputs.frame()
    }

    fun stop() {
        client?.disconnect()
        client = null
    }

    private fun next(): Outcome {
        stop()
        val e = candidates.getOrNull(++index)
            ?: return notReached()
        val c = parts.sync.newClient(transport(e), config)
        wire(c)
        client = c
        parts.link.client = c
        c.connect(e.host, e.port, name)
        return Outcome.Pending
    }

    private fun wire(c: ReplicationClient) {
        val players = parts.players
        c.onEvent(SessionEvent.PLAYER_INFO) { r -> receivePlayer(r, c.clientId) }
        c.onEvent(SessionEvent.PLAYER_LEFT) { r -> players.remove(r.readVarInt(), r.readString()) }
        c.onEvent(SessionEvent.PINGS) { r -> players.setPings(SessionCodec.readPings(r)) }
        c.onEvent(SessionEvent.SHARED_SET) { r -> parts.shared.receive(r) }
        c.onEvent(SessionEvent.MESSAGE) { r ->
            parts.messages.receive(r.readVarInt(), r.readString(), NetValueCodec.read(r))
        }
        c.onEvent(SessionEvent.SCENE_LOAD) { r -> parts.scenes.receive(r.readString(), r.readVarInt()) }
        c.onEvent(SessionEvent.JOINED) { onJoined() }
    }

    /** What the local player set while joining goes to the host now. */
    private fun onJoined() {
        parts.link.synced = true
        val me = parts.players.local
        if (me.ready) parts.link.toHost(SessionEvent.SET_READY, SessionCodec.int(1))
        me.data.forEach { (k, v) -> parts.link.toHost(SessionEvent.SET_DATA, SessionCodec.keyValue(k, v)) }
    }

    /**
     * The local entry keeps what this client wrote itself (the host's copy may be a round trip behind). Players in the
     * host's welcome are not news; later ones raise [PLAYER_JOINED].
     */
    private fun receivePlayer(r: NetReader, localId: Int) {
        val players = parts.players
        if (players.local.id != localId) players.startJoin(localId)
        val p = SessionCodec.readPlayer(r, localId)
        val old = players[p.id]
        when {
            p.id == localId && old != null -> players.store(p.copy(ready = old.ready, data = old.data))
            !parts.link.synced -> players.store(p)
            old == null -> {
                players.store(p)
                parts.link.emit(PLAYER_JOINED, mapOf("id" to p.id))
            }
            else -> players.update(p.copy(pingMs = old.pingMs))
        }
    }

    private fun notReached() = Outcome.Failed(NetFailure(NetCause.HOST_UNREACHABLE, unreachable))

    private fun ended(failure: NetFailure?): NetFailure = when (failure?.cause) {
        null, NetCause.CONNECTION_LOST -> NetFailure(NetCause.CONNECTION_LOST, JoinMessages.CONNECTION_LOST)
        NetCause.HOST_LEFT -> NetFailure(NetCause.HOST_LEFT, JoinMessages.HOST_LEFT)
        else -> failure
    }
}
