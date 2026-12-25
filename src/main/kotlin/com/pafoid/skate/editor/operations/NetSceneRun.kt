package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.net.session.NetSessionFrameSystem
import com.pafoid.skate.engine.net.session.NetSessionSystem
import com.pafoid.skate.engine.net.session.NetWorld
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import com.pafoid.skate.engine.scripting.runtime.ScriptNetEntities
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

data class NetRunOptions(val clients: Int, val latencyMs: Long = 0L, val loss: Float = 0f) {
    val peers: List<String> get() = (0..clients).map(NetTestHarness::peerName)

    companion object {
        private const val NEEDS_CLIENTS = "'latencyMs' and 'loss' need 'clients'"

        fun parse(args: OpArgs): NetRunOptions? {
            val latency = args.optString("latencyMs")?.let { args.int("latencyMs", 0).toDouble() }
            val loss = args.optString("loss")?.let { args.float("loss", 0f).toDouble() }
            return of(args.int("clients", 0).takeIf { it != 0 }, latency, loss) { _, message ->
                throw OpFailure(message)
            }
        }

        fun of(
            clients: Int?,
            latencyMs: Double?,
            loss: Double?,
            refuse: (option: String, message: String) -> Nothing,
        ): NetRunOptions? {
            if (clients == null) {
                if (latencyMs != null) refuse("latencyMs", NEEDS_CLIENTS)
                if (loss != null) refuse("loss", NEEDS_CLIENTS)
                return null
            }
            val most = NetTestHarness.MAX_CLIENTS
            if (clients !in 1..most) refuse("clients", "'clients' must be 1..$most")
            val delay = latencyMs ?: 0.0
            if (delay < 0) refuse("latencyMs", "'latencyMs' must be 0 or more")
            val share = loss ?: 0.0
            if (share !in 0.0..1.0) refuse("loss", "'loss' must be 0..1")
            return NetRunOptions(clients, delay.toLong(), share.toFloat())
        }
    }
}

internal object NetSceneRun {
    const val DOC = "With 'clients' it runs a host and that many clients of the scene over an in-process network " +
        "(no sockets) and reports PASS/FAIL lines under 'net'; it fails when a client did not connect or a peer did " +
        "not load the host's scene"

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

    class Played(val played: HeadlessPlayEngine.Played, val checks: List<String>, val peers: List<PeerReport>) {
        val passed: Boolean get() = checks.none { it.startsWith(NetTestHarness.FAIL) }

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
                val engine = HeadlessPlayEngine(
                    session.projectFile, session.engine.logger, host.online, ownsOnline = false,
                ).also { engines += it }
                engine.engine.random.reseed(session.runSeed)
                val log = prefix(NetTestHarness.peerName(i + 1))
                prepared += engine.prepare(source.name, snapshot, module, log, joinPlay = true)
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

    fun prefix(peer: String) = "[$peer] "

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

    private fun netWorld(session: EditorSession, engine: Engine) = NetWorld(
        loadScene = SceneLoads(session, engine)::load,
        entities = ScriptNetEntities(
            engine.scriptSpawner,
            { engine.sceneManager.currentScene },
            { engine.logger.log(it, LoggerService.LogLevel.WARN) },
        ),
        input = { engine.systemManager.getSystem<InputSystem>()?.reader },
    )
}

internal class NetPlayWorlds(
    private val harness: NetTestHarness,
    private val worlds: List<EnginePlayWorld>,
    private val sceneName: String,
) : PlayWorld {
    private val added = ArrayList<Pair<Engine, System>>()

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

    private fun attach(peer: NetTestHarness.Peer, engine: Engine) {
        listOf(NetSessionSystem(peer.session) { harness.nowMs }, NetSessionFrameSystem(peer.session)).forEach {
            engine.systemManager.addSystem(it)
            added += engine to it
        }
        val previous = engine.netSession
        engine.netSession = { peer.session }
        detach += { engine.netSession = previous }
    }

    fun release() {
        added.forEach { (engine, system) -> engine.systemManager.removeSystem(system) }
        added.clear()
        detach.asReversed().forEach { it() }
        detach.clear()
        harness.leave()
    }
}

private class SceneLoads(private val session: EditorSession, private val engine: Engine) {
    private var holdsUntouchedCopy = true

    fun load(name: String, opened: (Boolean) -> Unit): Boolean {
        val isPrepared = holdsUntouchedCopy && engine.sceneManager.currentScene?.name == name
        holdsUntouchedCopy = false
        val source = session.scenes.firstOrNull { it.name == name }
        if (!isPrepared && source != null) {
            EnginePlayWorld.load(engine, name, ScenePlaySnapshot.capture(source, session.engine.serializer))
        }
        val isLoaded = isPrepared || source != null
        if (isLoaded) opened(true)
        return isLoaded
    }
}
