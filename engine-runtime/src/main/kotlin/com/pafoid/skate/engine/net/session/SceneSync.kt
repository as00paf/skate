package com.pafoid.skate.engine.net.session

/**
 * Scene loads for everyone. The host loads, tells every player (`SceneLoad(name, epoch)`), then stops replicating the
 * old scene's objects; each player lets go of them at that message, loads and reports back. [SCENE_READY] is raised
 * once every player loaded, or after [timeoutMs], when the ones that did not are dropped. Offline it is a plain load.
 * The [loader] may open the scene after its call returns: each side goes on only once the scene is open
 * ([NetWorld.loadScene]).
 */
internal class SceneSync(
    private val link: SessionLink,
    private val players: NetPlayers,
    loader: (name: String, opened: (Boolean) -> Unit) -> Boolean,
    private val timeoutMs: Long = SCENE_READY_TIMEOUT_MS,
) {
    private class Pending(val epoch: Int, val deadlineMs: Long) {
        val loaded = hashSetOf(HOST_ID)
    }

    private var scene: String? = null
    private var epoch = 0
    private var pending: Pending? = null
    private val opener = SceneOpener(loader)
    private val queued = ArrayDeque<Pair<String, Int>>()

    /** Runs once a scene this session asked for is open: on the host after it told the players. */
    var loaded: () -> Unit = {}

    /** True while a scene asked for is not open here yet. */
    val loading: Boolean get() = queued.isNotEmpty() || opener.isOpening

    /** Kicks a player that did not load in time, with a reason. */
    var drop: (id: Int, reason: String) -> Unit = { _, _ -> }

    fun load(name: String, nowMs: Long): Boolean {
        val refusal = when {
            link.isClient -> "only the host loads scenes for everyone"
            name.isBlank() -> "no scene name"
            !opener.open(name) { ok -> if (ok) onHostOpened(name, nowMs) else logNotLoaded(name) } -> notLoaded(name)
            else -> null
        }
        if (refusal != null) {
            link.log("loadScene refused: $refusal")
            return false
        }
        return true
    }

    private fun onHostOpened(name: String, nowMs: Long) {
        scene = name
        epoch++
        pending = Pending(epoch, nowMs + timeoutMs)
        link.toClients(SessionEvent.SCENE_LOAD, SessionCodec.sceneLoad(name, epoch))
        loaded()
    }

    private fun logNotLoaded(name: String) = link.log(notLoaded(name))

    fun sendCurrentTo(clientId: Int) {
        val name = scene ?: return
        link.toClients(SessionEvent.SCENE_LOAD, SessionCodec.sceneLoad(name, epoch), clientId)
    }

    fun onLoaded(id: Int, epoch: Int) {
        pending?.takeIf { it.epoch == epoch }?.loaded?.add(id)
    }

    fun receive(name: String, epoch: Int) {
        link.client?.leaveScene()
        queued += name to epoch
    }

    /** Runs the newest load the host asked for (outside the network poll), or checks whether everyone loaded. */
    fun step(nowMs: Long) {
        if (queued.isNotEmpty() && link.connected) {
            val (name, e) = queued.last()
            queued.clear()
            scene = name
            epoch = e
            val accepted = opener.open(name) { ok -> if (ok) onClientOpened(e) else logNotLoaded(name) }
            if (!accepted) logNotLoaded(name)
        }
        val p = pending ?: return
        val missing = players.all.map { it.id }.filter { it !in p.loaded }
        if (missing.isNotEmpty() && nowMs < p.deadlineMs) return
        pending = null
        missing.forEach { drop(it, DID_NOT_LOAD) }
        link.emit(SCENE_READY, mapOf("scene" to scene, "epoch" to p.epoch))
    }

    private fun onClientOpened(epoch: Int) {
        loaded()
        link.toHost(SessionEvent.SCENE_LOADED, SessionCodec.int(epoch))
    }

    fun reset() {
        scene = null
        opener.forget()
        pending = null
        queued.clear()
    }
}

/** Opens scenes one after the other: only the newest accepted one answers, a refused one leaves it under way. */
private class SceneOpener(private val loader: (name: String, opened: (Boolean) -> Unit) -> Boolean) {
    private var opening: Any? = null

    val isOpening: Boolean get() = opening != null

    fun open(name: String, then: (Boolean) -> Unit): Boolean {
        val before = opening
        val mine = Any()
        opening = mine
        val accepted = loader(name) { ok ->
            if (opening === mine) {
                opening = null
                then(ok)
            }
        }
        if (!accepted && opening === mine) opening = before
        return accepted
    }

    fun forget() {
        opening = null
    }
}

private fun notLoaded(name: String) = "scene '$name' did not load"

const val SCENE_READY_TIMEOUT_MS = 20_000L
const val DID_NOT_LOAD = "did not load the scene in time"
