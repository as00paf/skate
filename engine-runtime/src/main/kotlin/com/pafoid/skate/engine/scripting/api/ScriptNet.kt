package com.pafoid.skate.engine.scripting.api

import org.joml.Vector3f

/**
 * `ctx.net`: the game's online session. Host a game, join one by code or address, see the players, share match state,
 * send messages, read each player's input on the host and spawn objects for everyone. Offline (no session started) the
 * local game is its own host with one local player, so the same script runs in single player.
 *
 * Results arrive as events on `ctx.events`: `net.hosted`, `net.connected`, `net.failed {cause, reason}`,
 * `net.disconnected {cause, reason}`, `net.code {code}`, `net.playerJoined {id}`, `net.playerLeft {id, reason}`,
 * `net.playerChanged {id}`, `net.shared {key}`, `net.sceneReady` and `net.inviteAccepted {id, joined}`. Values sent
 * over the network are null, booleans, numbers, text, vectors (sent as `{x, y, z}` maps) and lists or string-keyed maps
 * of those, at most 1000 bytes each. Nothing here throws: a refused call returns false (or null) and the console says
 * why.
 */
@Suppress("TooManyFunctions") // One member per part of the session, as in the design (NET-22 §3).
interface ScriptNet {
    /** `offline`, `hosting`, `joining`, `connected` or `failed`. */
    val status: String

    /** Why the last join failed or the game ended; null after a clean [leave]. */
    val failure: String?

    /**
     * [failure] as a stable code to compare, the `cause` of `net.failed` and `net.disconnected`: `hostUnreachable`,
     * `codeNotFound`, `versionMismatch`, `serverFull`, `hostLeft`, ... Null when [failure] is.
     */
    val failureCause: String?

    /** True while hosting or connected; false offline and while joining. */
    val isOnline: Boolean

    /** True on the host, and offline (the local game is its own host). */
    val isHost: Boolean

    /** The hosted game's join code (Steam lobby or online service), null when there is none. */
    val code: String?

    /** Match clock in seconds: the host's tick; clients use their estimate of it. */
    val time: Double

    /** Host: the local and public addresses to show players who join by address. */
    val addresses: List<String>

    /** Host: false refuses new players (true in the lobby). */
    var acceptingPlayers: Boolean

    /**
     * Starts hosting. [options]: `maxPlayers`, `visibility` (`public`, `friends` or `code`), `name` (the player's
     * name), `tags` (text map shown and filtered by [findGames]). The result arrives as `net.hosted` or `net.failed`.
     */
    fun host(options: Map<String, Any?> = emptyMap()): Boolean

    /**
     * Joins by a join code (a Steam lobby's code, or the online service's). [options]: `name`, the player's name
     * (without one, the leaderboard name or the Steam name). The result arrives as `net.connected` or `net.failed`.
     */
    fun join(code: String, options: Map<String, Any?> = emptyMap()): Boolean

    /**
     * Joins a host directly: `203.0.113.5` (the project's port), `203.0.113.5:27016` or `[2001:db8::5]:27015`.
     * [options] as for [join].
     */
    fun joinAddress(address: String, options: Map<String, Any?> = emptyMap()): Boolean

    /** Lists public Steam games whose tags include every entry of [tags]; empty without Steam. */
    fun findGames(tags: Map<String, String> = emptyMap(), onResult: (List<ScriptNetGame>) -> Unit)

    /** Joins a game from [findGames]. [options] as for [join]. */
    fun joinGame(game: ScriptNetGame, options: Map<String, Any?> = emptyMap()): Boolean

    /**
     * Joins the Steam lobby [lobbyId], the `id` of `net.inviteAccepted` (after [leave] when already in a game).
     * [options] as for [join].
     */
    fun joinLobby(lobbyId: String, options: Map<String, Any?> = emptyMap()): Boolean

    /** Opens Steam's invite-friends dialog for the game in progress; false offline or without Steam. */
    fun invite(): Boolean

    /** Ends the session (the host's leaving ends it for everyone) and goes back offline. */
    fun leave()

    /**
     * Host: every player loads the scene [name], again when it is the running one; `net.sceneReady` follows once all
     * loaded. Offline: a plain load.
     */
    fun loadScene(name: String): Boolean

    /** The players in join order (the host first); offline only the local player. */
    val players: List<ScriptNetPlayer>

    /** This game's player. */
    val localPlayer: ScriptNetPlayer

    /** The player [id], or null when no such player is in the game. */
    fun player(id: Int): ScriptNetPlayer?

    /** Sets the local player's ready flag, seen by everyone. */
    fun setReady(ready: Boolean)

    /** Sets a key of the local player's data (team, cosmetics), seen by everyone; null removes it. */
    fun setPlayerData(key: String, value: Any?): Boolean

    /**
     * Match state the host writes and everyone reads (phase, countdown, standings). A client's writes are refused.
     * Changes reach every player once per step, and `net.shared {key}` tells them. Assign a new list or map to change
     * one; changing it in place is not sent.
     */
    val shared: MutableMap<String, Any?>

    /**
     * Sends the message [name] with [payload], reliable and ordered. A client sends to the host only; the host sends to
     * player [to], or to everyone (itself included) when [to] is null.
     */
    fun send(name: String, payload: Any? = null, to: Int? = null): Boolean

    /** Calls [handler] with the sender's player id and the payload of each message [name] this game receives. */
    fun on(name: String, handler: (from: Int, payload: Any?) -> Unit)

    /**
     * Player [playerId]'s actions (the project's net actions): on the host any player's, elsewhere only the local
     * player's (which is `ctx.input`). Null for unknown players and for other players on a client.
     */
    fun input(playerId: Int): ScriptInput?

    /**
     * Host: spawns the prefab [prefab] for every player, owned by player [owner], at [position] and [rotation] (Euler
     * degrees) when given. Offline: a plain spawn. Clients: null.
     */
    fun spawn(prefab: String, owner: Int = 0, position: Vector3f? = null, rotation: Vector3f? = null): ScriptEntity?

    /** Host (or offline): removes [entity] for every player. False on clients. */
    fun despawn(entity: ScriptEntity): Boolean

    /** The id of the player who owns [entity]; null when it is not replicated. */
    fun owner(entity: ScriptEntity): Int?

    /** True when the local player owns [entity]; offline always true. */
    fun isMine(entity: ScriptEntity): Boolean

    /** Host: gives [entity] to player [playerId] (a steal). False offline and on clients. */
    fun setOwner(entity: ScriptEntity, playerId: Int): Boolean
}

/** A player in the game. Player 0 is the host. [data] is what that player set with `setPlayerData`. */
@Suppress("LongParameterList") // One value per player property, as NetPlayer.
class ScriptNetPlayer(
    val id: Int,
    val name: String,
    val isLocal: Boolean,
    val isHost: Boolean,
    val pingMs: Int,
    val ready: Boolean,
    val data: Map<String, Any?>,
)

/** A game listed by `findGames`. [id] is the Steam lobby id, as text. */
class ScriptNetGame(
    val id: String,
    val hostName: String,
    val players: Int,
    val maxPlayers: Int,
    val tags: Map<String, String>,
)

/** No session (tools, tests): offline, one local player, every online call refused. */
@Suppress("TooManyFunctions") // ScriptNet's members
object NoScriptNet : ScriptNet {
    private val me = ScriptNetPlayer(0, "", isLocal = true, isHost = true, pingMs = 0, ready = false, data = emptyMap())

    override val status: String get() = "offline"
    override val failure: String? get() = null
    override val failureCause: String? get() = null
    override val isOnline: Boolean get() = false
    override val isHost: Boolean get() = true
    override val code: String? get() = null
    override val time: Double get() = 0.0
    override val addresses: List<String> get() = emptyList()
    override var acceptingPlayers: Boolean
        get() = false
        set(value) = Unit

    override fun host(options: Map<String, Any?>): Boolean = false
    override fun join(code: String, options: Map<String, Any?>): Boolean = false
    override fun joinAddress(address: String, options: Map<String, Any?>): Boolean = false
    override fun findGames(tags: Map<String, String>, onResult: (List<ScriptNetGame>) -> Unit) = onResult(emptyList())
    override fun joinGame(game: ScriptNetGame, options: Map<String, Any?>): Boolean = false
    override fun joinLobby(lobbyId: String, options: Map<String, Any?>): Boolean = false
    override fun invite(): Boolean = false
    override fun leave() = Unit
    override fun loadScene(name: String): Boolean = false
    override val players: List<ScriptNetPlayer> get() = listOf(me)
    override val localPlayer: ScriptNetPlayer get() = me
    override fun player(id: Int): ScriptNetPlayer? = me.takeIf { id == 0 }
    override fun setReady(ready: Boolean) = Unit
    override fun setPlayerData(key: String, value: Any?): Boolean = false

    /** Nothing is kept: a new empty map on each read. */
    override val shared: MutableMap<String, Any?> get() = mutableMapOf()
    override fun send(name: String, payload: Any?, to: Int?): Boolean = false
    override fun on(name: String, handler: (from: Int, payload: Any?) -> Unit) = Unit
    override fun input(playerId: Int): ScriptInput? = null
    override fun spawn(prefab: String, owner: Int, position: Vector3f?, rotation: Vector3f?): ScriptEntity? = null
    override fun despawn(entity: ScriptEntity): Boolean = false
    override fun owner(entity: ScriptEntity): Int? = null
    override fun isMine(entity: ScriptEntity): Boolean = true
    override fun setOwner(entity: ScriptEntity, playerId: Int): Boolean = false
}
