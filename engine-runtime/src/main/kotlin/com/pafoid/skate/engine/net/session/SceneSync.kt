package com.pafoid.skate.engine.net.session

/**
 * Scene loads for everyone. The host loads, stops replicating the old scene's objects and tells every player
 * (`SceneLoad(name, epoch)`); each player loads and reports back. [SCENE_READY] is raised once every player loaded,
 * or after [timeoutMs], when the ones that did not are dropped. Offline it is a plain load.
 */
internal class SceneSync(
    private val link: SessionLink,
    private val players: NetPlayers,
    private val loader: (String) -> Boolean,
    private val timeoutMs: Long = SCENE_READY_TIMEOUT_MS,
) {
    private class Pending(val epoch: Int, val deadlineMs: Long) {
        val loaded = hashSetOf(HOST_ID)
    }

    private var scene: String? = null
    private var epoch = 0
    private var pending: Pending? = null
    private val queued = ArrayDeque<Pair<String, Int>>()

    /** Runs after a scene this session asked for loaded: on the host after it told the players. */
    var loaded: () -> Unit = {}

    /** True while a scene the host asked for waits to load here. */
    val loading: Boolean get() = queued.isNotEmpty()

    /** Kicks a player that did not load in time, with a reason. */
    var drop: (id: Int, reason: String) -> Unit = { _, _ -> }

    fun load(name: String, nowMs: Long): Boolean {
        val refusal = when {
            link.isClient -> "only the host loads scenes for everyone"
            name.isBlank() -> "no scene name"
            !loader(name) -> "scene '$name' did not load"
            else -> null
        }
        if (refusal != null) {
            link.log("loadScene refused: $refusal")
            return false
        }
        link.server?.let { s -> s.netIds.forEach(s::despawn) }
        scene = name
        epoch++
        pending = Pending(epoch, nowMs + timeoutMs)
        link.toClients(SessionEvent.SCENE_LOAD, SessionCodec.sceneLoad(name, epoch))
        loaded()
        return true
    }

    fun sendCurrentTo(clientId: Int) {
        val name = scene ?: return
        link.toClients(SessionEvent.SCENE_LOAD, SessionCodec.sceneLoad(name, epoch), clientId)
    }

    fun onLoaded(id: Int, epoch: Int) {
        pending?.takeIf { it.epoch == epoch }?.loaded?.add(id)
    }

    fun receive(name: String, epoch: Int) {
        queued += name to epoch
    }

    /** Runs loads the host asked for (outside the network poll), or checks whether everyone loaded. */
    fun step(nowMs: Long) {
        while (queued.isNotEmpty() && link.connected) {
            val (name, e) = queued.removeFirst()
            scene = name
            epoch = e
            if (loader(name)) {
                loaded()
                link.toHost(SessionEvent.SCENE_LOADED, SessionCodec.int(e))
            } else {
                link.log("scene '$name' did not load")
            }
        }
        val p = pending ?: return
        val missing = players.all.map { it.id }.filter { it !in p.loaded }
        if (missing.isNotEmpty() && nowMs < p.deadlineMs) return
        pending = null
        missing.forEach { drop(it, DID_NOT_LOAD) }
        link.emit(SCENE_READY, mapOf("scene" to scene, "epoch" to p.epoch))
    }

    fun reset() {
        scene = null
        pending = null
        queued.clear()
    }
}

const val SCENE_READY_TIMEOUT_MS = 20_000L
const val DID_NOT_LOAD = "did not load the scene in time"
