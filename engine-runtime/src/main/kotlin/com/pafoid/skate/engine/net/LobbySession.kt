package com.pafoid.skate.engine.net

import com.pafoid.skate.engine.platform.LobbyInfo
import com.pafoid.skate.engine.platform.LobbyVisibility
import com.pafoid.skate.engine.platform.PlatformServices

/**
 * Lobby flow on [PlatformServices]: picks the transport and address for a [ReplicationServer] or [ReplicationClient].
 * With platform lobbies and a [PeerNetwork], [host] publishes the host's peer id and protocol version as lobby data and
 * [join] checks the protocol, then connects over [PeerTransport]. Without them, [host] uses direct UDP and clients call
 * [joinDirect]. The transport in [State.Ready] belongs to the replication object that uses it, which closes it.
 */
class LobbySession(
    private val platform: PlatformServices,
    private val config: NetConfig = NetSettings.config,
    private val protocolVersion: Int = config.protocolVersion,
    private val directTransport: () -> Transport = { UdpTransport() },
    private val peerTransport: (PeerNetwork) -> Transport = { PeerTransport(it) },
) {
    enum class Role { HOST, CLIENT }

    sealed interface State {
        object Idle : State
        object Creating : State
        object Joining : State

        /** [lobby] is null in direct (no platform) mode. */
        data class Ready(val role: Role, val transport: Transport, val address: String, val port: Int, val lobby: LobbyInfo?) : State

        data class Failed(val reason: String, val cause: NetCause = NetCause.LOBBY_FAILED) : State
    }

    var state: State = State.Idle
        private set

    /** True when lobbies and peer networking come from the platform (Steam) and [config] does not force direct UDP. */
    val usesPlatform: Boolean
        get() = usesPlatformLobbies(platform, config)

    private var attempt = 0

    fun host(
        maxPlayers: Int = config.maxPlayers,
        visibility: LobbyVisibility = config.lobbyVisibility,
        directPort: Int = config.port,
        data: Map<String, String> = emptyMap(),
    ) {
        check(state !is State.Creating && state !is State.Joining) { "Lobby operation already in progress" }
        val peers = platform.peerNetwork
        if (!usesPlatform || peers == null) {
            state = State.Ready(Role.HOST, directTransport(), "", directPort, null)
            return
        }
        state = State.Creating
        val token = ++attempt
        val all = data + mapOf(
            LOBBY_KEY_HOST to peers.localPeerId.toString(),
            LOBBY_KEY_PROTOCOL to protocolVersion.toString(),
        )
        platform.lobbies.create(maxPlayers, visibility, all) { lobby ->
            if (token != attempt) { if (lobby != null) platform.lobbies.leave(); return@create }
            state = if (lobby == null) State.Failed("lobby create failed") else {
                State.Ready(Role.HOST, peerTransport(peers), peers.localPeerId.toString(), 0, lobby)
            }
        }
    }

    fun join(lobbyId: Long) {
        check(state !is State.Creating && state !is State.Joining) { "Lobby operation already in progress" }
        val peers = platform.peerNetwork
        if (!usesPlatform || peers == null) {
            state = State.Failed(
                if (config.transport == NetTransportMode.DIRECT) "lobbies off (direct transport); use joinDirect"
                else "lobbies unavailable without a platform; use joinDirect",
            )
            return
        }
        state = State.Joining
        val token = ++attempt
        platform.lobbies.join(lobbyId) { lobby ->
            if (token != attempt) { if (lobby != null) platform.lobbies.leave(); return@join }
            state = if (lobby == null) State.Failed("lobby join failed") else readyAsClient(peers, lobby)
        }
    }

    private fun readyAsClient(peers: PeerNetwork, lobby: LobbyInfo): State {
        val protocol = platform.lobbies.getData(LOBBY_KEY_PROTOCOL)?.toIntOrNull()
        val host = platform.lobbies.getData(LOBBY_KEY_HOST)?.toLongOrNull()
        val failure = when {
            protocol != protocolVersion -> State.Failed(
                "protocol mismatch (lobby $protocol, client $protocolVersion)", NetCause.VERSION_MISMATCH,
            )
            host == null -> State.Failed("lobby has no host")
            host == peers.localPeerId -> State.Failed("already the host of this lobby")
            else -> null
        }
        if (failure != null) {
            platform.lobbies.leave()
            return failure
        }
        return State.Ready(Role.CLIENT, peerTransport(peers), host.toString(), 0, lobby)
    }

    /** Connects to a host by address over the direct transport; works with and without a platform. */
    fun joinDirect(host: String, port: Int = config.port) {
        check(state !is State.Creating && state !is State.Joining) { "Lobby operation already in progress" }
        attempt++
        state = State.Ready(Role.CLIENT, directTransport(), host, port, null)
    }

    /** Leaves the lobby (if any) and cancels a pending create/join. Does not close the transport. */
    fun leave() {
        attempt++
        if (platform.lobbies.current != null) platform.lobbies.leave()
        state = State.Idle
    }
}

/** True when [platform] gives lobbies and peer networking and [config] does not force direct UDP. */
fun usesPlatformLobbies(platform: PlatformServices, config: NetConfig): Boolean =
    config.transport == NetTransportMode.AUTO && platform.isPlatformAvailable && platform.peerNetwork != null

const val LOBBY_KEY_HOST = "skate_host_peer"
const val LOBBY_KEY_PROTOCOL = "skate_protocol"
