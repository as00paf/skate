package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.net.NetworkIdentity
import com.pafoid.skate.engine.net.session.NetEntities
import com.pafoid.skate.engine.net.session.NetSessionFrameSystem
import com.pafoid.skate.engine.net.session.NetSessionSystem
import com.pafoid.skate.engine.net.session.NetWorld
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** `scene.run`'s net options: [clients] clients beside the host, over a network with [latencyMs] and [loss]. */
data class NetRunOptions(val clients: Int, val latencyMs: Long = 0L, val loss: Float = 0f) {
    companion object {
        /** `clients`, `latencyMs` and `loss` of `scene.run`; null without `clients` (an offline run). */
        fun parse(args: OpArgs): NetRunOptions? {
            val clients = args.int("clients", 0)
            val latency = args.int("latencyMs", 0)
            val loss = args.float("loss", 0f)
            val online = clients != 0
            refuse(!online && (args.optString("latencyMs") != null || args.optString("loss") != null)) {
                "'latencyMs' and 'loss' need 'clients'"
            }
            val most = NetTestHarness.MAX_CLIENTS
            refuse(online && clients !in 1..most) { "'clients' must be 1..$most" }
            refuse(latency < 0) { "'latencyMs' must be 0 or more" }
            refuse(loss !in 0f..1f) { "'loss' must be 0..1" }
            return if (online) NetRunOptions(clients, latency.toLong(), loss) else null
        }

        private fun refuse(refused: Boolean, message: () -> String) {
            if (refused) throw OpFailure(message())
        }
    }
}

/**
 * `scene.run --clients N`: the host plays the scene on the session's [HeadlessPlayEngine] and each client
 * on one of its own, all over one [NetTestHarness] and stepped in lockstep. The input timeline plays on the host. The
 * game module (`Code/`) installs on every peer (the host starts the Play, each client joins it; the project scripts
 * stay on the host); every peer runs the engine's systems and the scene's scripts, which get that peer's own session
 * as `ctx.net`. What clients log reaches the session's log prefixed with `[Client n] `.
 */
internal object NetSceneRun {
    const val DOC = "With 'clients' it runs a host and that many clients of the scene over an in-process network " +
        "(no sockets) and reports PASS/FAIL lines under 'net'; it fails when a client did not connect or a peer did " +
        "not load the host's scene"

    /** `scene.run`'s net parameters. */
    val params = listOf(
        OpParam(
            "clients", OpParamType.INT, required = false,
            doc = "Online test: clients that join a host of the scene (1..${NetTestHarness.MAX_CLIENTS}, within the " +
                "project's max players); each plays on its own headless engine in lockstep with the host. The game " +
                "module (Code/) installs on every peer; the input timeline and the project scripts run on the host. " +
                "Each peer's scripts get their own session as ctx.net (isHost true only on the host)",
        ),
        OpParam(
            "latencyMs", OpParamType.INT, required = false,
            doc = "With 'clients': one-way delay of every datagram in milliseconds (default 0)",
        ),
        OpParam(
            "loss", OpParamType.FLOAT, required = false,
            doc = "With 'clients': share of datagrams dropped, 0..1 (default 0; seeded, so a run repeats)",
        ),
    )

    /**
     * [played]: the host's copy and every peer's script errors; [checks]: the harness's `PASS`/`FAIL` lines; [peers]:
     * each peer's name, status and players.
     */
    class Played(val played: HeadlessPlayEngine.Played, val checks: List<String>, val peers: List<PeerReport>) {
        val passed: Boolean get() = checks.none { it.startsWith(NetTestHarness.FAIL) }

        /** Fails the operation with every check when one failed. */
        fun failIfAnyFailed(scene: String, frames: Int) {
            if (passed) return
            val clients = peers.size - 1
            throw OpFailure(
                "Online run of scene '$scene' failed ($clients clients, $frames frames):\n" +
                    checks.joinToString("\n") { "  $it" },
            )
        }
    }

    data class PeerReport(
        val name: String,
        val status: String,
        val players: Int,
        val failure: String?,
        val logs: List<String>,
    )

    /** `net`: [Played.passed], the checks and each peer (name, status, players, failure, what its session logged). */
    fun JsonObjectBuilder.putNet(net: Played) {
        putJsonObject("net") {
            put("passed", net.passed)
            putJsonArray("checks") { net.checks.forEach { add(JsonPrimitive(it)) } }
            putJsonArray("peers") { net.peers.forEach { add(peerJson(it)) } }
        }
    }

    private fun peerJson(p: PeerReport) = buildJsonObject {
        put("name", p.name)
        put("status", p.status)
        put("players", p.players)
        p.failure?.let { put("failure", it) }
        putJsonArray("log") { p.logs.forEach { add(JsonPrimitive(it)) } }
    }

    /**
     * Plays [source] as a host and [options] clients; [module] installs on every peer. [play] steps the peers' worlds
     * (`ScenePlayer.play`).
     */
    fun play(
        session: EditorSession,
        source: Scene,
        module: ProjectModuleHost?,
        options: NetRunOptions,
        play: (PlayWorld) -> ScenePlayer.Run,
    ): Played {
        val config = session.project.network
        val most = NetTestHarness.maxClients(config)
        if (options.clients !in 1..most) {
            throw OpFailure("'clients' must be 1..$most (the project allows ${config.maxPlayers} players)")
        }
        val snapshot = ScenePlaySnapshot.capture(source, session.engine.serializer)
        val engines = ArrayList<HeadlessPlayEngine>()
        val prepared = ArrayList<HeadlessPlayEngine.Prepared>()
        try {
            val host = session.playEngine()
            prepared += host.prepare(source.name, snapshot, module, prefix(NetTestHarness.HOST_NAME))
            repeat(options.clients) { i ->
                // The host's engine owns the run's online client (one per process); the clients share it.
                val engine = HeadlessPlayEngine(
                    session.projectFile, session.engine.logger, host.online, ownsOnline = false,
                ).also { engines += it }
                val name = "${NetTestHarness.CLIENT_NAME} ${i + 1}"
                prepared += engine.prepare(source.name, snapshot, module, prefix(name), joinPlay = true)
            }
            val harness = NetTestHarness(options.clients, config, options.latencyMs, options.loss) { index ->
                netWorld(session, prepared[index].world.engine)
            }
            return playAll(harness, prepared, source.name, play)
        } finally {
            prepared.asReversed().forEach { runCatching { it.close() } }
            engines.forEach { runCatching { it.close() } }
        }
    }

    private fun prefix(peer: String) = "[$peer] "

    private fun playAll(
        harness: NetTestHarness,
        prepared: List<HeadlessPlayEngine.Prepared>,
        sceneName: String,
        play: (PlayWorld) -> ScenePlayer.Run,
    ): Played {
        val worlds = NetPlayWorlds(harness, prepared.map { it.world }, sceneName)
        try {
            val run = play(worlds)
            val host = HeadlessPlayEngine.Played(run, prepared.first().world.copy, prepared.flatMap { it.scriptErrors })
            val peers = harness.peers.map { p ->
                val session = p.session
                PeerReport(p.name, session.status.wireName, session.players.all.size, session.failure, p.logs.toList())
            }
            return Played(host, harness.checks(), peers)
        } finally {
            worlds.release()
        }
    }

    /**
     * A peer's game world on [engine]: a scene the host asks for is the run's copy when it is the one loaded, otherwise
     * the session's scene of that name. The loaded scene's NetworkIdentity objects are adopted. Spawning prefabs by id
     * needs the scripts' spawner, which comes with `ctx.net`, so a spawn is refused for now.
     */
    private fun netWorld(session: EditorSession, engine: Engine) = NetWorld(
        loadScene = { name, opened ->
            val loaded = when {
                engine.sceneManager.currentScene?.name == name -> true
                else -> session.scenes.firstOrNull { it.name == name }?.let { scene ->
                    EnginePlayWorld.load(engine, name, ScenePlaySnapshot.capture(scene, session.engine.serializer))
                    true
                } ?: false
            }
            if (loaded) opened(true)
            loaded
        },
        entities = SceneNetEntities(engine),
        input = { engine.systemManager.getSystem<InputSystem>()?.reader },
    )
}

/** The NetworkIdentity objects of [engine]'s current scene, for a [NetWorld]; prefab spawns are refused for now. */
internal class SceneNetEntities(private val engine: Engine) : NetEntities {
    override fun spawn(prefabId: String): GameObject? {
        val message = "Net spawn of prefab '$prefabId' refused: spawning by prefab id comes with ctx.net"
        engine.logger.logGame(message, LoggerService.LogLevel.WARN)
        return null
    }

    override fun despawn(go: GameObject) = go.destroy()

    override fun sceneObjects(): List<GameObject> {
        val scene = engine.sceneManager.currentScene ?: return emptyList()
        val found = ArrayList<GameObject>()
        fun visit(go: GameObject) {
            if (go.isDead) return
            if (go.getComponent<NetworkIdentity>() != null) found += go
            go.children.forEach(::visit)
        }
        scene.children.forEach(::visit)
        return found
    }
}

/**
 * Every peer's [EnginePlayWorld] as one [PlayWorld] for [ScenePlayer]: [start] wires each peer to its engine
 * ([attach]), starts them all, then connects; [step] moves the shared clock and steps each engine in peer order (host
 * first). The input timeline plays on the host's input system.
 */
internal class NetPlayWorlds(
    private val harness: NetTestHarness,
    private val worlds: List<EnginePlayWorld>,
    private val sceneName: String,
) : PlayWorld {
    private val added = ArrayList<Pair<Engine, System>>()

    /** What [attach] changed on each engine, undone by [release]. */
    private val detach = ArrayList<() -> Unit>()

    override val input: InputSystem? get() = worlds.first().input

    override fun start() {
        harness.peers.forEachIndexed { i, peer -> attach(peer, worlds[i].engine) }
        worlds.forEach { it.start() }
        if (!harness.connect(sceneName)) {
            throw OpFailure("The host could not start: " + harness.host.logs.joinToString("; "))
        }
    }

    override fun step(dt: Float) {
        harness.advance(dt)
        worlds.forEach { it.step(dt) }
    }

    override fun stop() = worlds.forEach { it.stop() }

    /**
     * Wires [peer] to [engine]: the session systems step its session on the harness clock, and the engine's scripts
     * get it as `ctx.net` (each peer its own, not the process-wide `Platform.session`).
     */
    private fun attach(peer: NetTestHarness.Peer, engine: Engine) {
        listOf(NetSessionSystem(peer.session) { harness.nowMs }, NetSessionFrameSystem(peer.session)).forEach {
            engine.systemManager.addSystem(it)
            added += engine to it
        }
        val previous = engine.netSession
        engine.netSession = { peer.session }
        detach += { engine.netSession = previous }
    }

    /** Removes the session systems, gives the engines back their `ctx.net` and ends every session. */
    fun release() {
        added.forEach { (engine, system) -> engine.systemManager.removeSystem(system) }
        added.clear()
        detach.asReversed().forEach { it() }
        detach.clear()
        harness.leave()
    }
}
