package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.net.NetworkIdentity
import com.pafoid.skate.engine.net.session.INVITE_ACCEPTED
import com.pafoid.skate.engine.net.session.NetEntities
import com.pafoid.skate.engine.net.session.NetGameInfo
import com.pafoid.skate.engine.net.session.NetPlayer
import com.pafoid.skate.engine.net.session.NetSession
import com.pafoid.skate.engine.net.session.SHARED_CHANGED
import com.pafoid.skate.engine.scripting.api.NoScriptNet
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.api.ScriptNet
import com.pafoid.skate.engine.scripting.api.ScriptNetGame
import com.pafoid.skate.engine.scripting.api.ScriptNetPlayer
import org.joml.Vector3f

/**
 * `ctx.net` over the engine's [NetSession] ([session], read at each call; null without one: then [NoScriptNet]
 * answers). [input] is the script's own `ctx.input`, the local player's input. Late callbacks (messages, the game
 * list) run through [deliver], which drops them once the script is gone and reports what they throw as the script's
 * error. Names and shared keys starting with `skate.` belong to the engine (replicated fields) and are refused.
 */
@Suppress("TooManyFunctions", "TooGenericExceptionCaught")
class GameScriptNet(
    private val session: () -> NetSession?,
    private val input: ScriptInput,
    private val env: ScriptFacadeEnv,
    private val deliver: (() -> Unit) -> Unit,
    private val warn: (String) -> Unit,
) : ScriptNet {
    private val readers = HashMap<InputReader, ScriptInput>()

    override val status: String get() = session()?.status?.wireName ?: NoScriptNet.status
    override val failure: String? get() = session()?.failure
    override val failureCause: String? get() = session()?.failureCause
    override val isOnline: Boolean get() = session()?.isOnline ?: false
    override val isHost: Boolean get() = session()?.isHost ?: true
    override val code: String? get() = session()?.code
    override val time: Double get() = session()?.time ?: 0.0
    override val addresses: List<String> get() = session()?.addresses.orEmpty()

    override var acceptingPlayers: Boolean
        get() = session()?.acceptingPlayers ?: false
        set(value) { session()?.acceptingPlayers = value }

    override fun host(options: Map<String, Any?>): Boolean =
        withSession("host") { it.host(NetValues.plainMap(options)) }

    override fun join(code: String, options: Map<String, Any?>): Boolean =
        withSession("join") { it.join(code, NetValues.plainMap(options)) }

    override fun joinAddress(address: String, options: Map<String, Any?>): Boolean =
        withSession("joinAddress") { it.joinAddress(address, NetValues.plainMap(options)) }

    override fun findGames(tags: Map<String, String>, onResult: (List<ScriptNetGame>) -> Unit) {
        val s = session() ?: return deliver { onResult(emptyList()) }
        val wanted = tags.entries.associate { (k, v) -> k.toString() to v.toString() }
        s.games.find(wanted) { games -> deliver { onResult(games.map(::game)) } }
    }

    override fun joinGame(game: ScriptNetGame, options: Map<String, Any?>): Boolean = joinLobby(game.id, options)

    override fun joinLobby(lobbyId: String, options: Map<String, Any?>): Boolean {
        val id = lobbyId.trim().toLongOrNull()
        if (id == null) {
            warn("net.joinLobby: '$lobbyId' is not a lobby id")
            return false
        }
        return withSession("joinLobby") { it.games.joinLobby(id, NetValues.plainMap(options)) }
    }

    override fun invite(): Boolean = session()?.games?.invite() ?: false

    override fun leave() {
        session()?.leave()
    }

    override fun loadScene(name: String): Boolean = withSession("loadScene") { it.loadScene(name) }

    override val players: List<ScriptNetPlayer>
        get() = session()?.players?.all?.map(::player) ?: NoScriptNet.players

    override val localPlayer: ScriptNetPlayer
        get() = session()?.players?.local?.let(::player) ?: NoScriptNet.localPlayer

    override fun player(id: Int): ScriptNetPlayer? {
        val s = session() ?: return NoScriptNet.player(id)
        return s.players[id]?.let(::player)
    }

    override fun setReady(ready: Boolean) {
        session()?.players?.setReady(ready)
    }

    override fun setPlayerData(key: String, value: Any?): Boolean =
        withSession("setPlayerData") { it.players.setData(key, NetValues.plain(value)) }

    override val shared: MutableMap<String, Any?>
        get() = session()?.shared?.let { ScriptSharedView(it, warn) } ?: NoScriptNet.shared

    override fun send(name: String, payload: Any?, to: Int?): Boolean {
        if (reserved(name, "send")) return false
        return withSession("send") { it.messages.send(name, NetValues.plain(payload), to) }
    }

    override fun on(name: String, handler: (from: Int, payload: Any?) -> Unit) {
        if (reserved(name, "on")) return
        val s = session() ?: return warn("net.on('$name'): no online session in this run")
        s.messages.on(name) { from, payload -> deliver { handler(from, payload) } }
    }

    override fun input(playerId: Int): ScriptInput? {
        val s = session()
        val localId = s?.players?.local?.id ?: NoScriptNet.localPlayer.id
        val reader = if (s == null || playerId == localId) null else s.inputs.reader(playerId)
        return when {
            playerId == localId -> input
            reader == null -> null
            else -> readers.getOrPut(reader) { ReaderScriptInput(reader) }
        }
    }

    override fun spawn(prefab: String, owner: Int, position: Vector3f?, rotation: Vector3f?): ScriptEntity? {
        val s = session()
        val refusal = when {
            position?.isFinite == false || rotation?.isFinite == false -> "the position or rotation is not finite"
            s == null -> "no online session in this run"
            else -> null
        }
        if (refusal != null) warn("net.spawn '$prefab': $refusal")
        val go = if (refusal == null) s?.objects?.spawn(prefab, owner, position, rotation) else null
        return go?.let { ScriptEntityImpl(it, env) }
    }

    override fun despawn(entity: ScriptEntity): Boolean {
        val go = (entity as? ScriptEntityImpl)?.gameObject ?: return false
        return withSession("despawn") { it.objects.despawn(go) }
    }

    override fun owner(entity: ScriptEntity): Int? =
        (entity as? ScriptEntityImpl)?.gameObject?.let { go -> session()?.objects?.owner(go) }

    override fun isMine(entity: ScriptEntity): Boolean {
        val go = (entity as? ScriptEntityImpl)?.gameObject ?: return false
        return session()?.objects?.isMine(go) ?: true
    }

    override fun setOwner(entity: ScriptEntity, playerId: Int): Boolean {
        val go = (entity as? ScriptEntityImpl)?.gameObject ?: return false
        return withSession("setOwner") { it.objects.setOwner(go, playerId) }
    }

    private inline fun withSession(what: String, block: (NetSession) -> Boolean): Boolean {
        val s = session()
        if (s == null) {
            warn("net.$what: no online session in this run")
            return false
        }
        return try {
            block(s)
        } catch (e: RuntimeException) {
            warn("net.$what: ${e.message ?: e.javaClass.simpleName}")
            false
        }
    }

    private fun reserved(name: String, what: String): Boolean {
        val isReserved = name.startsWith(NetValues.RESERVED_PREFIX)
        if (isReserved) {
            warn("net.$what('$name'): names starting with '${NetValues.RESERVED_PREFIX}' belong to the engine")
        }
        return isReserved
    }

    private companion object {
        fun player(p: NetPlayer) = ScriptNetPlayer(p.id, p.name, p.isLocal, p.isHost, p.pingMs, p.ready, p.data)

        fun game(g: NetGameInfo) = ScriptNetGame(g.id.toString(), g.hostName, g.players, g.maxPlayers, g.tags)
    }
}

/**
 * The scripts' view of the session's shared state: the engine's own keys (`skate.`, replicated fields) are hidden
 * and refused, values are made sendable ([NetValues.plain]).
 */
internal class ScriptSharedView(
    private val shared: MutableMap<String, Any?>,
    private val warn: (String) -> Unit,
) : AbstractMutableMap<String, Any?>() {
    override val entries: MutableSet<MutableMap.MutableEntry<String, Any?>>
        get() = shared.entries.filterTo(LinkedHashSet()) { !it.key.startsWith(NetValues.RESERVED_PREFIX) }

    override fun get(key: String): Any? = if (key.startsWith(NetValues.RESERVED_PREFIX)) null else shared[key]

    override fun containsKey(key: String): Boolean = !key.startsWith(NetValues.RESERVED_PREFIX) && key in shared

    override fun put(key: String, value: Any?): Any? {
        if (key.startsWith(NetValues.RESERVED_PREFIX)) {
            warn("net.shared: keys starting with '${NetValues.RESERVED_PREFIX}' belong to the engine")
            return null
        }
        return shared.put(key, NetValues.plain(value))
    }

    override fun remove(key: String): Any? = if (key.startsWith(NetValues.RESERVED_PREFIX)) null else shared.remove(key)

    override fun clear() = keys.toList().forEach { shared.remove(it) }
}

/** Script values as the network codec sends them. */
internal object NetValues {
    /** Message names and shared keys the engine uses for itself. */
    const val RESERVED_PREFIX = "skate."

    /**
     * [v] as plain values: maps (a Lua table, a JavaScript object) become string-keyed maps, lists and arrays lists,
     * vectors `{x, y, z}` maps; numbers, text and booleans stay. Anything else is left for the codec to refuse.
     */
    fun plain(v: Any?): Any? = when (v) {
        null, is Boolean, is String, is Int, is Long, is Double, is Float -> v
        is Number -> v.toDouble()
        is Vector3f -> mapOf("x" to v.x.toDouble(), "y" to v.y.toDouble(), "z" to v.z.toDouble())
        is Map<*, *> -> v.entries.associateTo(LinkedHashMap()) { (k, value) -> k.toString() to plain(value) }
        is Iterable<*> -> v.map(::plain)
        is Array<*> -> v.map(::plain)
        else -> v
    }

    fun plainMap(m: Map<String, Any?>): Map<String, Any?> = m.entries.associate { (k, v) -> k to plain(v) }
}

/**
 * The engine's [NetEntities]: prefabs spawn through the scripts' spawner ([ScriptSpawner.prefab], a project prefab
 * path or an engine prefab id) into the loaded scene [root]; despawned objects leave it and are destroyed.
 */
@Suppress("TooGenericExceptionCaught")
class ScriptNetEntities(
    private val spawner: ScriptSpawner,
    private val root: () -> GameObject?,
    private val warn: (String) -> Unit = {},
) : NetEntities {
    override fun spawn(prefabId: String): GameObject? {
        val scene = root()
        val go = scene?.let {
            try {
                spawner.prefab(prefabId) ?: null.also { warn("Net spawn '$prefabId': no such prefab") }
            } catch (e: RuntimeException) {
                null.also { warn("Net spawn '$prefabId': ${e.message ?: e.javaClass.simpleName}") }
            }
        }
        if (scene == null) warn("Net spawn '$prefabId': no scene is loaded")
        go?.let { scene?.addChild(it) }
        return go
    }

    override fun despawn(go: GameObject) {
        go.parent?.removeChild(go)
        destroyTree(go)
    }

    override fun sceneObjects(): List<GameObject> =
        root()?.getAllChildren()?.filter { it.getComponent<NetworkIdentity>() != null }.orEmpty()

    private fun destroyTree(go: GameObject) {
        go.children.toList().forEach(::destroyTree)
        try {
            go.destroy()
        } catch (e: RuntimeException) {
            warn("Destroying '${go.name}' failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}

/**
 * Sends the `net.*` events of the run's session ([session], checked on each [listen]) to [post] while [running]. The
 * engine's own shared keys (`skate.`) stay hidden, and `net.inviteAccepted`'s lobby id is text: script numbers cannot
 * hold a Steam id exactly.
 */
class NetScriptEvents(
    private val session: () -> NetSession?,
    private val running: () -> Boolean,
    private val post: (name: String, data: Map<String, Any?>) -> Unit,
) {
    private var listened: NetSession? = null

    fun listen() {
        val s = session()
        if (s == null || s === listened) return
        listened = s
        s.addListener { name, data ->
            val key = data["key"] as? String
            val engineKey = name == SHARED_CHANGED && key?.startsWith(NetValues.RESERVED_PREFIX) == true
            if (s === listened && running() && !engineKey) {
                post(name, if (name == INVITE_ACCEPTED) data + ("id" to data["id"]?.toString()) else data)
            }
        }
    }
}
