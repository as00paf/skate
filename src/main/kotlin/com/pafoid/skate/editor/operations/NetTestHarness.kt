package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.net.InMemoryNetwork
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.session.NetSession
import com.pafoid.skate.engine.net.session.NetStatus
import com.pafoid.skate.engine.net.session.NetTransports
import com.pafoid.skate.engine.net.session.NetWorld
import com.pafoid.skate.engine.platform.NoOpPlatformServices
import kotlin.random.Random

/**
 * One host and [clientCount] clients of the same game in one process: each peer has its own [NetSession]
 * on one [InMemoryNetwork] (no sockets) with [latencyMs] of delay and [loss] (0..1) of the datagrams dropped, seeded
 * so a run repeats. Every peer shares one clock: [advance] moves it, then the caller steps every peer's world, whose
 * session systems read [nowMs] (lockstep). [connect] hosts, loads the scene for everyone and joins the clients;
 * [checks] tells what worked as `PASS`/`FAIL` lines.
 *
 * @param world the game world of each peer, by its index (0 is the host, then the clients from 1)
 */
class NetTestHarness(
    val clientCount: Int,
    private val config: NetConfig,
    latencyMs: Long = 0L,
    loss: Float = 0f,
    seed: Long = DEFAULT_SEED,
    world: (index: Int) -> NetWorld,
) {
    init {
        require(clientCount in 1..maxClients(config)) {
            "clients must be 1..${maxClients(config)} (the project allows ${config.maxPlayers} players), " +
                "was $clientCount"
        }
        require(latencyMs >= 0L) { "latency must be 0 or more milliseconds, was $latencyMs" }
        require(loss in 0f..1f) { "loss must be 0..1, was $loss" }
    }

    /** One peer: [index] 0 is the host. [logs] holds what its session logged, [loaded] the scenes its world loaded. */
    class Peer(val index: Int, val name: String, val session: NetSession) {
        val logs = ArrayList<String>()
        val loaded = ArrayList<String>()
        val events = ArrayList<Pair<String, Map<String, Any?>>>()
        val isHost: Boolean get() = index == 0
    }

    val net = InMemoryNetwork().also { network ->
        network.latencyMs = latencyMs
        if (loss > 0f) {
            val random = Random(seed)
            network.dropFilter = { _, _, _ -> random.nextFloat() < loss }
        }
    }

    val peers: List<Peer> = (0..clientCount).map { index ->
        val name = peerName(index)
        lateinit var peer: Peer
        val game = world(index)
        val tracked = NetWorld(
            loadScene = { scene, opened ->
                game.loadScene(scene) { ok ->
                    if (ok) peer.loaded += scene
                    opened(ok)
                }
            },
            entities = game.entities,
            bodies = game.bodies,
            input = game.input,
        )
        val session = NetSession(
            NoOpPlatformServices(name),
            tracked,
            config = { config },
            transports = NetTransports(direct = { net.createTransport() }),
            log = { peer.logs += it },
        )
        peer = Peer(index, name, session)
        session.addListener { event, data -> peer.events += event to data }
        peer
    }

    val host: Peer get() = peers.first()
    val clients: List<Peer> get() = peers.drop(1)

    /** The shared clock in milliseconds, as the network stamps deliveries. */
    val nowMs: Long get() = net.nowMs

    private var clockMs = 0.0
    private var scene: String? = null

    /**
     * The host hosts and loads [sceneName] for everyone (its own world already holds it), then every client joins the
     * host's address. False when the host could not start; the clients' joins finish over the next steps.
     */
    fun connect(sceneName: String): Boolean {
        scene = sceneName
        val hosting = host.session.host(mapOf("maxPlayers" to clientCount + 1)) && host.session.loadScene(sceneName)
        if (hosting) clients.forEach { it.session.joinAddress("$LOOPBACK:${config.port}") }
        return hosting
    }

    /** Moves the shared clock by [dt] seconds; step every peer's world after it. */
    fun advance(dt: Float) {
        clockMs += dt * MS_PER_SECOND
        net.nowMs = clockMs.toLong()
    }

    /** One lockstep step without engines: [advance], then each session's fixed step and frame. */
    fun stepSessions(dt: Float) {
        advance(dt)
        peers.forEach {
            it.session.fixedStep(nowMs)
            it.session.frame(dt)
        }
    }

    /**
     * What the run reached, one line per check: the host hosts every player, each client is connected and sees every
     * player, and every peer's world loaded the host's scene. Each line starts with `PASS` or `FAIL`.
     */
    fun checks(): List<String> {
        val expected = clientCount + 1
        val lines = ArrayList<String>()
        val hostPlayers = host.session.players.all.size
        lines += check(host.session.status == NetStatus.HOSTING && hostPlayers == expected) {
            "${host.name} ${statusOf(host)} with $hostPlayers of $expected players"
        }
        clients.forEach { c ->
            val seen = c.session.players.all.size
            lines += check(c.session.status == NetStatus.CONNECTED && seen == expected) {
                "${c.name} ${statusOf(c)}, sees $seen of $expected players"
            }
        }
        val missing = peers.filter { scene == null || scene !in it.loaded }.map { it.name }
        lines += check(missing.isEmpty()) {
            if (missing.isEmpty()) {
                "scene '$scene' loaded on every peer"
            } else {
                "scene '$scene' not loaded on ${missing.joinToString()}"
            }
        }
        return lines
    }

    /** Every peer leaves (the host last, so the clients do not see it end the game). */
    fun leave() {
        clients.forEach { runCatching { it.session.leave() } }
        runCatching { host.session.leave() }
    }

    private fun statusOf(peer: Peer): String = buildString {
        append(peer.session.status.wireName)
        peer.session.failure?.let { append(" ($it)") }
    }

    private fun check(ok: Boolean, text: () -> String) = (if (ok) PASS else FAIL) + " " + text()

    companion object {
        const val HOST_NAME = "Host"
        const val CLIENT_NAME = "Client"
        const val PASS = "PASS"
        const val FAIL = "FAIL"

        /** A cap for one run: each client is a whole headless engine. */
        const val MAX_CLIENTS = 8
        const val DEFAULT_SEED = 1L
        private const val LOOPBACK = "127.0.0.1"
        private const val MS_PER_SECOND = 1000.0

        fun peerName(index: Int): String = if (index == 0) HOST_NAME else "$CLIENT_NAME $index"

        fun maxClients(config: NetConfig): Int = minOf(MAX_CLIENTS, config.maxPlayers - 1)
    }
}
