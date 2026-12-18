package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.net.HostEndpoint
import com.pafoid.skate.engine.net.LobbySession
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.platform.LobbyVisibility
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
    private val inbox = ConcurrentLinkedQueue<() -> Unit>()

    var lobby: LobbySession? = null
    var host: SessionHost? = null
    var client: SessionClient? = null
    var hostPort = 0
    var nowMs = 0L
    var offlineTicks = 0L
    var localName: String = platform.localUserName
    var status = NetStatus.OFFLINE
    var failure: String? = null
    var code: String? = null
    var publicAddress: String? = null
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
            is SessionClient.Outcome.Failed -> fail(outcome.reason)
            is SessionClient.Outcome.Disconnected -> {
                end(NetStatus.OFFLINE, outcome.reason)
                link.emit(DISCONNECTED, mapOf("reason" to outcome.reason))
            }
        }
    }

    fun fail(reason: String) {
        end(NetStatus.FAILED, reason)
        log("online: $reason")
        link.emit(FAILED, mapOf("reason" to reason))
    }

    /** Closes whatever runs and goes back to one local player, then reports [status] and [failure]. */
    fun end(status: NetStatus, failure: String?) {
        codes.end()
        host?.stop()
        client?.stop()
        lobby?.leave()
        host = null
        client = null
        lobby = null
        code = null
        publicAddress = null
        acceptingPlayers = true
        parts.reset(localName)
        this.status = status
        this.failure = failure
    }
}

/** Starts hosting and joining for a [SessionCore]. */
internal class SessionStarter(private val core: SessionCore) {
    init {
        core.connect = ::connect
    }

    fun begin(options: Map<String, Any?>) {
        core.localName = options["name"]?.toString()?.takeIf { it.isNotBlank() } ?: core.platform.localUserName
        core.end(NetStatus.OFFLINE, null)
        core.codes.newAttempt()
    }

    fun host(maxPlayers: Int, visibility: String) {
        val cfg = core.config()
        val lobby = newLobby()
        lobby.host(maxPlayers, lobbyVisibility(visibility), cfg.port)
        core.status = NetStatus.HOSTING
        awaitLobby(maxPlayers, publishCode = visibility == VISIBILITY_CODE)
    }

    fun joinCode(code: String) {
        core.status = NetStatus.JOINING
        core.codes.resolve(code)
    }

    fun connect(candidates: List<HostEndpoint>) {
        core.status = NetStatus.JOINING
        val lobby = newLobby()
        val c = SessionClient(core.parts, core.config(), core.localName, candidates) {
            lobby.joinDirect(it.host, it.port)
            (lobby.state as LobbySession.State.Ready).transport
        }
        core.client = c
        core.onClientStep(c.start())
    }

    /** Platform lobbies answer later (on the platform's callbacks): check again at each step until then. */
    private fun awaitLobby(maxPlayers: Int, publishCode: Boolean) {
        val lobby = core.lobby ?: return
        when (val s = lobby.state) {
            is LobbySession.State.Ready -> startHost(s, maxPlayers, publishCode)
            is LobbySession.State.Failed -> core.fail(s.reason)
            else -> core.post { awaitLobby(maxPlayers, publishCode) }
        }
    }

    private fun startHost(ready: LobbySession.State.Ready, maxPlayers: Int, publishCode: Boolean) {
        val h = SessionHost(core.parts, core.config(), ready.transport, maxPlayers) { core.acceptingPlayers }
        core.host = h
        core.hostPort = ready.port
        h.start(ready.port)
        core.status = NetStatus.HOSTING
        core.link.emit(HOSTED, emptyMap())
        if (publishCode && ready.lobby == null) core.codes.publish(core.config(), ready.port)
    }

    private fun newLobby(): LobbySession {
        val t = core.transports
        return LobbySession(core.platform, core.config(), directTransport = t.direct, peerTransport = t.peer)
            .also { core.lobby = it }
    }
}

private fun lobbyVisibility(visibility: String) = when (visibility) {
    VISIBILITY_PUBLIC -> LobbyVisibility.PUBLIC
    VISIBILITY_FRIENDS -> LobbyVisibility.FRIENDS_ONLY
    else -> LobbyVisibility.PRIVATE
}
