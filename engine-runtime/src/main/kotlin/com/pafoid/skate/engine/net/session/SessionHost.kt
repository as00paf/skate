package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.net.NetCause
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetFailure
import com.pafoid.skate.engine.net.NetValueCodec
import com.pafoid.skate.engine.net.ReplicationServer
import com.pafoid.skate.engine.net.Transport
import kotlin.math.roundToInt

/** The host's side of a session: admits players, relays what they write and keeps their pings. */
internal class SessionHost(
    private val parts: SessionParts,
    config: NetConfig,
    transport: Transport,
    private val maxPlayers: Int,
    private val accepting: () -> Boolean,
) {
    val server = ReplicationServer(transport, config = config)
    private val players = parts.players
    private val leaveReasons = HashMap<Int, String>()
    private var nextPingsMs = Long.MIN_VALUE

    init {
        server.admission = { _ ->
            when {
                !accepting() -> NetFailure(NetCause.NOT_ACCEPTING, NOT_ACCEPTING)
                players.all.size >= maxPlayers -> NetFailure(NetCause.SERVER_FULL, SERVER_FULL)
                else -> null
            }
        }
        server.onClientJoined = ::onJoined
        server.onClientLeft = { id -> players.remove(id, leaveReasons.remove(id) ?: LEFT) }
        server.onEvent(SessionEvent.SET_READY) { id, r ->
            val ready = r.readVarInt() != 0
            players[id]?.let { players.update(it.copy(ready = ready)) }
        }
        server.onEvent(SessionEvent.SET_DATA) { id, r ->
            val key = r.readString()
            val value = NetValueCodec.read(r)
            players[id]?.let { p -> players.withData(p, key, value)?.let(players::update) }
        }
        server.onEvent(SessionEvent.MESSAGE) { id, r ->
            r.readVarInt()
            parts.messages.receive(id, r.readString(), NetValueCodec.read(r))
        }
        server.onEvent(SessionEvent.SCENE_LOADED) { id, r -> parts.scenes.onLoaded(id, r.readVarInt()) }
        parts.scenes.drop = { id, reason -> kick(id, NetFailure(NetCause.SCENE_TIMEOUT, reason)) }
        parts.link.server = server
        parts.sync.attach(server)
    }

    fun start(port: Int) = server.start(port)

    private fun kick(id: Int, failure: NetFailure) {
        leaveReasons[id] = failure.reason
        server.kick(id, failure)
    }

    fun step(nowMs: Long) {
        server.poll(nowMs)
        parts.inputs.beginStep()
        server.processInputs(parts.inputs::receive)
        parts.step(nowMs)
        if (nowMs >= nextPingsMs) {
            nextPingsMs = nowMs + PING_INTERVAL_MS
            val pings = players.all.associate { it.id to server.rttMs(it.id).roundToInt() }
            players.setPings(pings)
            parts.link.toClients(SessionEvent.PINGS, SessionCodec.pings(pings))
        }
        server.tick()
    }

    fun stop() {
        parts.scenes.drop = { _, _ -> }
        server.stop()
    }

    /** The newcomer gets the players, the shared state and the scene, then JOINED; the others get the newcomer. */
    private fun onJoined(id: Int, name: String) {
        val newcomer = NetPlayer(id, name, false, false, 0, false, emptyMap())
        players.store(newcomer)
        players.all.forEach { parts.link.toClients(SessionEvent.PLAYER_INFO, SessionCodec.player(it), id) }
        players.all.filter { it.id != id && it.id != HOST_ID }
            .forEach { parts.link.toClients(SessionEvent.PLAYER_INFO, SessionCodec.player(newcomer), it.id) }
        parts.link.emit(PLAYER_JOINED, mapOf("id" to id))
        parts.shared.sendAllTo(id)
        parts.scenes.sendCurrentTo(id)
        parts.link.toClients(SessionEvent.JOINED, ByteArray(0), id)
    }
}

/** The session parts both sides drive. */
internal class SessionParts(
    val link: SessionLink,
    val players: NetPlayers,
    val scenes: SceneSync,
    val sync: SessionObjectSync,
    val inputs: NetInputs,
) {
    val shared = SharedState(link)
    val messages = NetMessages(link, players)
    val objects: NetObjects get() = sync.objects

    /** One step's work after the network poll, in the same order on every side. */
    fun step(nowMs: Long) {
        scenes.step(nowMs)
        sync.step()
        messages.dispatchLocal()
        shared.flush()
    }

    fun reset(localName: String) {
        link.server = null
        link.client = null
        link.synced = false
        players.reset(HOST_ID, localName)
        shared.reset()
        messages.reset()
        scenes.reset()
        inputs.reset()
    }
}

const val NOT_ACCEPTING = "the game is not accepting players"
const val SERVER_FULL = "server full"
const val LEFT = "left"
private const val PING_INTERVAL_MS = 1000L
