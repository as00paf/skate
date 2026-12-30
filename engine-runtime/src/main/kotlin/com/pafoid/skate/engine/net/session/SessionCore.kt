package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.net.HostEndpoint
import com.pafoid.skate.engine.net.JoinMessages
import com.pafoid.skate.engine.net.LanAddresses
import com.pafoid.skate.engine.net.LobbySession
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetFailure
import com.pafoid.skate.engine.platform.LobbyVisibility
import com.pafoid.skate.engine.platform.NEUTRAL_PLAYER_NAME
import com.pafoid.skate.engine.platform.PlatformServices
import java.util.concurrent.ConcurrentLinkedQueue

/** A [NetSession]'s state and step: what runs, what happened, and the work handed back from other threads. */
internal class SessionCore(
    val platform: PlatformServices,
    world: NetWorld,
    val config: () -> NetConfig,
    val joinCodes: JoinCodeService?,
    val transports: NetTransports,
    val log: (String) -> Unit,
) {
    val listeners = ArrayList<(name: String, data: Map<String, Any?>) -> Unit>()
    val link = SessionLink(log) { name, data -> listeners.toList().forEach { it(name, data) } }
    val parts: SessionParts
    val codes = SessionCodes(this)
    val lobbies = SessionLobbies(this)
    private val inbox = ConcurrentLinkedQueue<() -> Unit>()

    var lobby: LobbySession? = null
    var host: SessionHost? = null
    var client: SessionClient? = null
    var hostPort = 0
    var nowMs = 0L
    var offlineTicks = 0L
    var defaultName: () -> String = { platform.localUserName }
        set(value) {
            field = value
            if (busy() == null) {
                localName = playerNameOf(value())
                parts.players.store(parts.players.local.copy(name = localName))
            }
        }
    var localName: String = playerNameOf(platform.localUserName)
    var status = NetStatus.OFFLINE
    var failure: NetFailure? = null
    var code: String? = null
    var publicAddress: String? = null
    var lanAddresses: List<String> = emptyList()
    var acceptingPlayers = true

    /** Starts a client on resolved addresses ([SessionStarter.connect]). */
    var connect: (List<HostEndpoint>) -> Unit = {}

    init {
        val players = NetPlayers(link)
        val scenes = SceneSync(link, players, world.loadScene)
        val objects = NetObjects(link, players, world)
        val sync = SessionObjectSync(link, scenes, world, objects)
        val inputs = NetInputs(link, players, config, world.input)
        parts = SessionParts(link, players, scenes, sync, inputs)
        players.reset(HOST_ID, localName)
    }

    /** Runs [action] on the session's thread at the next step. */
    fun post(action: () -> Unit) {
        inbox += action
    }

    fun step(nowMs: Long) {
        this.nowMs = nowMs
        repeat(inbox.size) { inbox.poll()?.invoke() }
        val h = host
        val c = client
        when {
            h != null -> h.step(nowMs)
            c != null -> onClientStep(c.step(nowMs))
            else -> {
                parts.step(nowMs)
                offlineTicks++
            }
        }
    }

    fun onClientStep(outcome: SessionClient.Outcome) {
        when (outcome) {
            SessionClient.Outcome.Pending -> Unit
            SessionClient.Outcome.Joined -> {
                status = NetStatus.CONNECTED
                link.emit(CONNECTED, emptyMap())
            }
            is SessionClient.Outcome.Failed -> fail(outcome.failure)
            is SessionClient.Outcome.Disconnected -> {
                end(NetStatus.OFFLINE, outcome.failure)
                link.emit(DISCONNECTED, eventData(outcome.failure))
            }
        }
    }

    fun fail(failure: NetFailure) {
        end(NetStatus.FAILED, failure)
        log("online: ${failure.reason}")
        link.emit(FAILED, eventData(failure))
    }

    /** Why a new host or join is refused now, or null. */
    fun busy(): String? = when (status) {
        NetStatus.OFFLINE, NetStatus.FAILED -> null
        else -> "already ${status.wireName}; leave first"
    }

    /** Logs [refusal] for [what]; true when there is one. */
    fun refused(what: String, refusal: String?): Boolean {
        if (refusal != null) log("$what refused: $refusal")
        return refusal != null
    }

    /** Closes whatever runs and goes back to one local player, then reports [status] and [failure]. */
    fun end(status: NetStatus, failure: NetFailure?) {
        codes.end()
        lobbies.newAttempt()
        host?.stop()
        client?.stop()
        lobby?.leave()
        host = null
        client = null
        lobby = null
        code = null
        publicAddress = null
        lanAddresses = emptyList()
        acceptingPlayers = true
        parts.reset(localName)
        this.status = status
        this.failure = failure
    }
}

/** What a failure event carries: the stable `cause` to compare and the `reason` to show. */
internal fun eventData(failure: NetFailure): Map<String, Any?> =
    mapOf("cause" to failure.cause.wireName, "reason" to failure.reason)

/** [raw] without control characters and at most [MAX_PLAYER_NAME] long; [NEUTRAL_PLAYER_NAME] when nothing is left. */
internal fun playerNameOf(raw: String): String =
    raw.filterNot(Char::isISOControl).trim().take(MAX_PLAYER_NAME).ifEmpty { NEUTRAL_PLAYER_NAME }

const val MAX_PLAYER_NAME = 32

/** Starts hosting and joining for a [SessionCore]. */
internal class SessionStarter(private val core: SessionCore) {
    init {
        core.connect = ::connect
    }

    fun begin(options: Map<String, Any?>) {
        core.localName = playerNameOf(options["name"]?.toString().orEmpty().ifBlank { core.defaultName() })
        core.end(NetStatus.OFFLINE, null)
        core.codes.newAttempt()
        core.lobbies.newAttempt()
    }

    fun host(maxPlayers: Int, visibility: String, tags: Map<String, String>) {
        val cfg = core.config()
        val lobby = newLobby()
        val data = if (lobby.usesPlatform) core.lobbies.hostData(visibility, tags) else emptyMap()
        lobby.host(maxPlayers, lobbyVisibility(visibility), cfg.port, data)
        core.status = NetStatus.HOSTING
        awaitLobby(maxPlayers, publishCode = visibility == VISIBILITY_CODE)
    }

    fun joinCode(code: String) {
        core.status = NetStatus.JOINING
        if (core.lobbies.available) core.lobbies.resolve(code, ::joinLobby) else core.codes.resolve(code)
    }

    /** Joins a platform lobby, then its host over the platform's peer network. */
    fun joinLobby(lobbyId: Long) {
        core.status = NetStatus.JOINING
        val lobby = newLobby()
        lobby.join(lobbyId)
        awaitJoin(lobby)
    }

    private fun awaitJoin(lobby: LobbySession) {
        if (core.lobby !== lobby) return
        when (val s = lobby.state) {
            is LobbySession.State.Ready -> {
                val host = HostEndpoint(s.address, core.config().port)
                val unreachable = JoinMessages.PLATFORM_HOST_UNREACHABLE
                val c = SessionClient(core.parts, core.config(), core.localName, listOf(host), unreachable) {
                    s.transport
                }
                core.client = c
                core.onClientStep(c.start())
            }
            is LobbySession.State.Failed -> core.fail(NetFailure(s.cause, s.reason))
            else -> core.post { awaitJoin(lobby) }
        }
    }

    fun connect(candidates: List<HostEndpoint>) {
        core.status = NetStatus.JOINING
        val lobby = newLobby()
        val unreachable = JoinMessages.unreachableHost(candidates.first().port)
        val c = SessionClient(core.parts, core.config(), core.localName, candidates, unreachable) {
            lobby.joinDirect(it.host, it.port)
            (lobby.state as LobbySession.State.Ready).transport
        }
        core.client = c
        core.onClientStep(c.start())
    }

    /** Platform lobbies answer later (on the platform's callbacks): check again at each step until then. */
    private fun awaitLobby(maxPlayers: Int, publishCode: Boolean) {
        val lobby = core.lobby ?: return
        awaitLobby(lobby, maxPlayers, publishCode)
    }

    private fun awaitLobby(lobby: LobbySession, maxPlayers: Int, publishCode: Boolean) {
        if (core.lobby !== lobby) return
        when (val s = lobby.state) {
            is LobbySession.State.Ready -> startHost(s, maxPlayers, publishCode)
            is LobbySession.State.Failed -> core.fail(NetFailure(s.cause, s.reason))
            else -> core.post { awaitLobby(lobby, maxPlayers, publishCode) }
        }
    }

    private fun startHost(ready: LobbySession.State.Ready, maxPlayers: Int, publishCode: Boolean) {
        val h = SessionHost(core.parts, core.config(), ready.transport, maxPlayers) { core.acceptingPlayers }
        core.host = h
        core.hostPort = ready.port
        if (ready.lobby == null) core.lanAddresses = core.joinCodes?.lanAddresses?.invoke() ?: LanAddresses.local()
        h.start(ready.port)
        core.status = NetStatus.HOSTING
        core.link.emit(HOSTED, emptyMap())
        when {
            ready.lobby != null -> core.lobbies.hosted()
            publishCode -> core.codes.publish(core.config(), ready.port)
        }
    }

    private fun newLobby(): LobbySession {
        val t = core.transports
        return LobbySession(core.platform, core.config(), directTransport = t.direct, peerTransport = t.peer)
            .also { core.lobby = it }
    }
}

/**
 * A code game is a public lobby that [SessionLobbies.find] filters out: invisible lobbies would also hide it from
 * friends, but whether Steam's lobby search finds them is unverified (docs/online-join-codes.md, Steam builds).
 */
private fun lobbyVisibility(visibility: String) = when (visibility) {
    VISIBILITY_PUBLIC, VISIBILITY_CODE -> LobbyVisibility.PUBLIC
    VISIBILITY_FRIENDS -> LobbyVisibility.FRIENDS_ONLY
    else -> LobbyVisibility.PRIVATE
}
