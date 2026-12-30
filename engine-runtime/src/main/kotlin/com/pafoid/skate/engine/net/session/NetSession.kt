package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.net.HostEndpoint
import com.pafoid.skate.engine.net.JoinCode
import com.pafoid.skate.engine.net.JoinCodeResolver
import com.pafoid.skate.engine.net.JoinMessages
import com.pafoid.skate.engine.net.LanAddresses
import com.pafoid.skate.engine.net.NetCause
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetSettings
import com.pafoid.skate.engine.net.PeerNetwork
import com.pafoid.skate.engine.net.PeerTransport
import com.pafoid.skate.engine.net.Transport
import com.pafoid.skate.engine.net.UdpTransport
import com.pafoid.skate.engine.platform.PlatformServices
import kotlinx.coroutines.CoroutineScope

enum class NetStatus(val wireName: String) {
    OFFLINE("offline"),
    HOSTING("hosting"),
    JOINING("joining"),
    CONNECTED("connected"),
    FAILED("failed"),
}

/** Service join codes: [resolver] requests run in [scope]; [lanAddresses] go with a published code. */
class JoinCodeService(
    val resolver: JoinCodeResolver,
    val scope: CoroutineScope,
    val lanAddresses: () -> List<String> = LanAddresses::local,
)

class NetTransports(
    val direct: () -> Transport = { UdpTransport() },
    val peer: (PeerNetwork) -> Transport = { PeerTransport(it) },
)

/**
 * A game's online session: host, join by code or address, leave, scene loads for everyone, the player list, shared
 * match state, messages and replicated objects ([objects]). It outlives scene loads; drive it with [fixedStep] once
 * per fixed step and [frame] once per frame ([NetSessionSystem]). Offline it reports one local player who is the
 * host, so the same game code runs in single player. Results arrive as events ([addListener]): [HOSTED], [CONNECTED], [FAILED], [DISCONNECTED], [CODE]
 * and the player, shared state and scene events.
 */
class NetSession(
    platform: PlatformServices,
    world: NetWorld,
    config: () -> NetConfig = { NetSettings.config },
    joinCodes: JoinCodeService? = null,
    transports: NetTransports = NetTransports(),
    log: (String) -> Unit = {},
) {
    private val core = SessionCore(platform, world, config, joinCodes, transports, log)
    private val starter = SessionStarter(core)

    /** Steam lobbies: the game list, lobby joins and invites. */
    val games: NetGames = NetGames(core, starter)

    val players: NetPlayers get() = core.parts.players
    val shared: SharedState get() = core.parts.shared
    val messages: NetMessages get() = core.parts.messages

    /** Each player's sampled actions on the host ([NetConfig.netActions]). */
    val inputs: NetInputs get() = core.parts.inputs

    /** Spawning for everyone, owners ([NetObjects.setOwner]) and [NetObjects.isMine]. */
    val objects: NetObjects get() = core.parts.objects

    val status: NetStatus get() = core.status

    /** Why the last join failed or the session ended; null after a clean [leave]. */
    val failure: String? get() = core.failure?.reason

    /** [failure] as a stable code to compare ([NetCause.wireName]), as `cause` in the failure events. */
    val failureCause: String? get() = core.failure?.cause?.wireName

    /** The hosted game's join code, null when there is none. */
    val code: String? get() = core.code

    /**
     * The local player's name when hosting or joining without a `name` option, read at each of them: the platform's
     * name by default, the player's leaderboard name in a run without Steam. It never identifies the computer.
     */
    var defaultName: () -> String
        get() = core.defaultName
        set(value) { core.defaultName = value }

    /** Host: false refuses new players. */
    var acceptingPlayers: Boolean
        get() = core.acceptingPlayers
        set(value) { core.acceptingPlayers = value }

    val isOnline: Boolean get() = status == NetStatus.HOSTING || status == NetStatus.CONNECTED

    /** True from [host] or a join until the game ends: a pause must not stop it, other players depend on it. */
    val isActive: Boolean get() = isOnline || status == NetStatus.JOINING

    val isHost: Boolean get() = !core.link.isClient

    /** Match clock in seconds: the host's tick; clients estimate it. */
    val time: Double get() {
        val tickRate = core.config().tickRate.toDouble()
        return core.host?.server?.let { it.currentTick / tickRate }
            ?: core.link.client?.let { it.estimatedServerTick / it.serverTickRate }
            ?: (core.offlineTicks / tickRate)
    }

    /**
     * Where players reach a direct host: its LAN addresses, read once when hosting starts, and, once a join code is
     * published, its public one. Cheap enough to read every frame.
     */
    val addresses: List<String> get() {
        if (core.host == null || core.lobby?.usesPlatform == true) return emptyList()
        return (core.lanAddresses + listOfNotNull(core.publicAddress))
            .map { HostEndpoint(it, core.hostPort).toString() }
            .distinct()
    }

    fun addListener(listener: (name: String, data: Map<String, Any?>) -> Unit) {
        core.listeners += listener
    }

    /**
     * Starts hosting. [options]: `maxPlayers`, `visibility` (`public`, `friends` or `code`), `name` (the player's,
     * [defaultName] without one), `tags` (a map of strings, shown and filtered by [findGames]). With `code`, the code
     * comes from the platform's lobbies (Steam) or, without them, from the join code service. False (and a log line)
     * on misuse.
     */
    fun host(options: Map<String, Any?> = emptyMap()): Boolean {
        val limit = core.config().maxPlayers
        val visibility = options["visibility"]?.toString() ?: VISIBILITY_FRIENDS
        val maxPlayers = (options["maxPlayers"] as? Number)?.toInt() ?: limit
        val refusal = busy() ?: when {
            visibility !in VISIBILITIES -> "visibility must be one of $VISIBILITIES, got '$visibility'"
            maxPlayers !in 1..limit -> "maxPlayers must be 1..$limit"
            else -> null
        }
        if (refused("host", refusal)) return false
        starter.begin(options)
        val tags = (options["tags"] as? Map<*, *>).orEmpty().entries
            .associate { (k, v) -> k.toString() to v.toString() }
        starter.host(maxPlayers, visibility, tags)
        return true
    }

    /**
     * Joins by a join code: a Steam lobby's code with platform lobbies, the service's otherwise. False (and a log line)
     * when the text is not a code or neither is there. [options]: `name`, the player's name ([defaultName] without
     * one).
     */
    fun join(code: String, options: Map<String, Any?> = emptyMap()): Boolean {
        val normalized = JoinCode.normalize(code)
        val refusal = busy() ?: when {
            normalized == null -> JoinMessages.invalidCode(code)
            core.joinCodes == null && !core.lobbies.available -> "join codes need Steam or the Skate online service"
            else -> null
        }
        if (refused("join", refusal) || normalized == null) return false
        starter.begin(options)
        starter.joinCode(normalized)
        return true
    }

    /**
     * Joins a direct host: `203.0.113.5` (the project's port), `203.0.113.5:27016` or `[2001:db8::5]:27015`.
     * [options] as [join].
     */
    fun joinAddress(address: String, options: Map<String, Any?> = emptyMap()): Boolean {
        val endpoint = HostEndpoint.parse(address, core.config().port)
        val refusal = busy() ?: if (endpoint == null) "'$address' is not an address" else null
        if (refused("joinAddress", refusal) || endpoint == null) return false
        starter.begin(options)
        starter.connect(listOf(endpoint))
        return true
    }

    /** Ends the session (a host's leaving ends it for everyone) and goes back offline. */
    fun leave() = core.end(NetStatus.OFFLINE, null)

    /**
     * Host: everyone loads [name]; [SCENE_READY] follows once all loaded. Offline: a plain load. The scene that is
     * already loaded is loaded again: its objects replicate anew and what was spawned in it is gone.
     */
    fun loadScene(name: String): Boolean = core.parts.scenes.load(name, core.nowMs)

    fun fixedStep(nowMs: Long) = core.step(nowMs)

    /** Interpolates what clients receive. */
    fun frame(dt: Float) {
        core.client?.frame(dt)
    }

    private fun busy(): String? = core.busy()

    private fun refused(what: String, refusal: String?): Boolean = core.refused(what, refusal)
}

const val VISIBILITY_PUBLIC = "public"
const val VISIBILITY_FRIENDS = "friends"
const val VISIBILITY_CODE = "code"
private val VISIBILITIES = listOf(VISIBILITY_PUBLIC, VISIBILITY_FRIENDS, VISIBILITY_CODE)
