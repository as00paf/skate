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

/** `scene.run`'s net options: [clients] clients beside the host, over a network with [latencyMs] and [loss]. */
data class NetRunOptions(val clients: Int, val latencyMs: Long = 0L, val loss: Float = 0f)

/**
 * `scene.run --clients N`: the host plays the scene on the session's [HeadlessPlayEngine] and each client
 * on one of its own, all over one [NetTestHarness] and stepped in lockstep. The input timeline plays on the host. The
 * game module (`Code/`) installs on the host only (it plays on one engine at a time); every peer runs the engine's
 * systems and the scene's scripts. What clients log reaches the session's log prefixed with `[Client n] `.
 */
internal object NetSceneRun {
    /** [played]: the host's copy, every peer's script errors; [checks]: the harness's `PASS`/`FAIL` lines; [peers]: each peer's name, status and players. */
    class Played(val played: HeadlessPlayEngine.Played, val checks: List<String>, val peers: List<PeerReport>)

    data class PeerReport(val name: String, val status: String, val players: Int, val failure: String?, val logs: List<String>)

    fun play(
        session: EditorSession,
        source: Scene,
        snapshot: ScenePlaySnapshot,
        player: ScenePlayer,
        frames: Int,
        module: ProjectModuleHost?,
        options: NetRunOptions,
    ): Played {
        val config = session.project.network
        if (options.clients !in 1..NetTestHarness.maxClients(config)) {
            throw OpFailure("'clients' must be 1..${NetTestHarness.maxClients(config)} (the project allows ${config.maxPlayers} players)")
        }
        val engines = ArrayList<HeadlessPlayEngine>()
        val prepared = ArrayList<HeadlessPlayEngine.Prepared>()
        try {
            prepared += session.playEngine().prepare(source.name, snapshot, module, logPrefix = "[${NetTestHarness.HOST_NAME}] ")
            repeat(options.clients) { i ->
                val engine = HeadlessPlayEngine(session.projectFile, session.engine.logger).also { engines += it }
                prepared += engine.prepare(source.name, snapshot, logPrefix = "[${NetTestHarness.CLIENT_NAME} ${i + 1}] ")
            }
            val harness = NetTestHarness(options.clients, config, options.latencyMs, options.loss) { index ->
                netWorld(session, prepared[index].world.engine)
            }
            val worlds = NetPlayWorlds(harness, prepared.map { it.world }, source.name)
            try {
                val run = player.play(worlds, frames)
                return Played(
                    HeadlessPlayEngine.Played(run, prepared.first().world.copy, prepared.flatMap { it.scriptErrors }),
                    harness.checks(),
                    harness.peers.map { p ->
                        PeerReport(p.name, p.session.status.wireName, p.session.players.all.size, p.session.failure, p.logs.toList())
                    },
                )
            } finally {
                worlds.release()
            }
        } finally {
            prepared.asReversed().forEach { runCatching { it.close() } }
            engines.forEach { runCatching { it.close() } }
        }
    }

    /**
     * A peer's game world on [engine]: a scene the host asks for is the run's copy when it is the one loaded, otherwise
     * the session's scene of that name. The loaded scene's NetworkIdentity objects are adopted. Spawning prefabs by id
     * needs the scripts' spawner, which comes with `ctx.net`, so a spawn is refused for now.
     */
    private fun netWorld(session: EditorSession, engine: Engine) = NetWorld(
        loadScene = { name ->
            when {
                engine.sceneManager.currentScene?.name == name -> true
                else -> session.scenes.firstOrNull { it.name == name }?.let { scene ->
                    EnginePlayWorld.load(engine, name, ScenePlaySnapshot.capture(scene, session.engine.serializer))
                    true
                } ?: false
            }
        },
        entities = SceneNetEntities(engine),
        input = { engine.systemManager.getSystem<InputSystem>()?.reader },
    )
}

/** The NetworkIdentity objects of [engine]'s current scene, for a [NetWorld]; prefab spawns are refused for now. */
internal class SceneNetEntities(private val engine: Engine) : NetEntities {
    override fun spawn(prefabId: String): GameObject? {
        engine.logger.logGame("Net spawn of prefab '$prefabId' refused: spawning by prefab id is not wired yet (it comes with ctx.net)", LoggerService.LogLevel.WARN)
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
 * Every peer's [EnginePlayWorld] as one [PlayWorld] for [ScenePlayer]: [start] starts them all, then connects;
 * [step] moves the shared clock and steps each engine in peer order (host first). The input timeline plays on the
 * host's input system.
 */
internal class NetPlayWorlds(
    private val harness: NetTestHarness,
    private val worlds: List<EnginePlayWorld>,
    private val sceneName: String,
) : PlayWorld {
    private val added = ArrayList<Pair<Engine, System>>()

    override val input: InputSystem? get() = worlds.first().input

    override fun start() {
        harness.peers.forEachIndexed { i, peer ->
            val engine = worlds[i].engine
            listOf(NetSessionSystem(peer.session) { harness.nowMs }, NetSessionFrameSystem(peer.session)).forEach {
                engine.systemManager.addSystem(it)
                added += engine to it
            }
        }
        worlds.forEach { it.start() }
        if (!harness.connect(sceneName)) throw OpFailure("The host could not start: " + harness.host.logs.joinToString("; "))
    }

    override fun step(dt: Float) {
        harness.advance(dt)
        worlds.forEach { it.step(dt) }
    }

    override fun stop() = worlds.forEach { it.stop() }

    /** Removes the session systems and ends every session. */
    fun release() {
        added.forEach { (engine, system) -> engine.systemManager.removeSystem(system) }
        added.clear()
        harness.leave()
    }
}
