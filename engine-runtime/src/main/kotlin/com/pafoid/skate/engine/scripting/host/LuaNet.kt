package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.api.ScriptNet
import com.pafoid.skate.engine.scripting.api.ScriptNetGame
import com.pafoid.skate.engine.scripting.api.ScriptNetPlayer
import org.joml.Vector3f
import org.luaj.vm2.LuaBoolean
import org.luaj.vm2.LuaDouble
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction

/**
 * `ctx.net` in Lua, with the Kotlin names: `status`, `isOnline`, `players`, `localPlayer`, ... are read live;
 * `acceptingPlayers` is also written. `shared` is a live table: `ctx.net.shared.phase = "race"` on the host, nil
 * removes a key (it cannot be iterated). Tables sent over the network become lists (keys 1..n) or string-keyed maps.
 * Players are tables `{id, name, isLocal, isHost, pingMs, ready, data}`, listed games `{id, hostName, players,
 * maxPlayers, tags}`.
 */
internal class LuaNet(
    private val entity: (ScriptEntity) -> LuaValue,
    private val unwrap: (LuaValue) -> ScriptEntity?,
    private val input: (ScriptInput) -> LuaValue,
    private val vector: (LuaValue) -> Vector3f?,
    private val value: (Any?) -> LuaValue,
) {
    fun table(net: ScriptNet): LuaTable = object : LuaTable() {
        init {
            fn("host") { a -> bool(net.host(options(a.arg(1)))) }
            fn("join") { a -> bool(net.join(a.checkjstring(1), options(a.arg(2)))) }
            fn("joinAddress") { a -> bool(net.joinAddress(a.checkjstring(1), options(a.arg(2)))) }
            fn("findGames") { a ->
                val (tags, onResult) = if (a.arg(1).isfunction()) {
                    emptyMap<String, String>() to a.arg(1)
                } else {
                    map(a.checktable(1)).mapValues { (_, v) -> v.toString() } to a.checkfunction(2)
                }
                net.findGames(tags) { games -> onResult.call(list(games.map(::game))) }
                LuaValue.NIL
            }
            fn("joinGame") { a -> bool(net.joinLobby(a.checktable(1).get("id").checkjstring(), options(a.arg(2)))) }
            fn("joinLobby") { a -> bool(net.joinLobby(a.checkjstring(1), options(a.arg(2)))) }
            fn("invite") { bool(net.invite()) }
            fn("leave") { net.leave(); LuaValue.NIL }
            fn("loadScene") { a -> bool(net.loadScene(a.checkjstring(1))) }
            fn("player") { a -> net.player(a.checkint(1))?.let(::player) ?: LuaValue.NIL }
            fn("setReady") { a -> net.setReady(a.checkboolean(1)); LuaValue.NIL }
            fn("setPlayerData") { a -> bool(net.setPlayerData(a.checkjstring(1), plain(a.arg(2)))) }
            fn("send") { a ->
                val to = if (a.isnil(3)) null else a.checkint(3)
                bool(net.send(a.checkjstring(1), plain(a.arg(2)), to))
            }
            fn("on") { a ->
                val handler = a.checkfunction(2)
                net.on(a.checkjstring(1)) { from, payload -> handler.call(LuaValue.valueOf(from), value(payload)) }
                LuaValue.NIL
            }
            fn("input") { a -> net.input(a.checkint(1))?.let(input) ?: LuaValue.NIL }
            fn("spawn") { a ->
                val owner = if (a.isnil(2)) 0 else a.checkint(2)
                net.spawn(a.checkjstring(1), owner, vector(a.arg(3)), vector(a.arg(4)))?.let(entity) ?: LuaValue.NIL
            }
            fn("despawn") { a -> bool(unwrap(a.arg(1))?.let(net::despawn) ?: false) }
            fn("owner") { a -> unwrap(a.arg(1))?.let(net::owner)?.let { LuaValue.valueOf(it) } ?: LuaValue.NIL }
            fn("isMine") { a -> bool(unwrap(a.arg(1))?.let(net::isMine) ?: false) }
            fn("setOwner") { a -> bool(unwrap(a.arg(1))?.let { net.setOwner(it, a.checkint(2)) } ?: false) }
        }

        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "status" -> LuaValue.valueOf(net.status)
            "failure" -> net.failure?.let { LuaValue.valueOf(it) } ?: LuaValue.NIL
            "failureCause" -> net.failureCause?.let { LuaValue.valueOf(it) } ?: LuaValue.NIL
            "isOnline" -> bool(net.isOnline)
            "isHost" -> bool(net.isHost)
            "code" -> net.code?.let { LuaValue.valueOf(it) } ?: LuaValue.NIL
            "time" -> LuaDouble.valueOf(net.time)
            "addresses" -> list(net.addresses.map { LuaValue.valueOf(it) })
            "acceptingPlayers" -> bool(net.acceptingPlayers)
            "players" -> list(net.players.map(::player))
            "localPlayer" -> player(net.localPlayer)
            "shared" -> sharedTable(net.shared)
            else -> super.get(key)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            if (key.tojstring() == "acceptingPlayers") {
                net.acceptingPlayers = value.checkboolean()
            } else {
                super.set(key, value)
            }
        }
    }

    private fun sharedTable(shared: MutableMap<String, Any?>): LuaTable = object : LuaTable() {
        override fun get(key: LuaValue): LuaValue = value(shared[key.tojstring()])

        override fun set(key: LuaValue, value: LuaValue) {
            if (value.isnil()) shared.remove(key.tojstring()) else shared[key.tojstring()] = plain(value)
        }
    }

    private fun player(p: ScriptNetPlayer): LuaTable = LuaTable().apply {
        set("id", LuaValue.valueOf(p.id))
        set("name", LuaValue.valueOf(p.name))
        set("isLocal", bool(p.isLocal))
        set("isHost", bool(p.isHost))
        set("pingMs", LuaValue.valueOf(p.pingMs))
        set("ready", bool(p.ready))
        set("data", value(p.data))
    }

    private fun game(g: ScriptNetGame): LuaTable = LuaTable().apply {
        set("id", LuaValue.valueOf(g.id))
        set("hostName", LuaValue.valueOf(g.hostName))
        set("players", LuaValue.valueOf(g.players))
        set("maxPlayers", LuaValue.valueOf(g.maxPlayers))
        set("tags", value(g.tags))
    }

    private fun options(v: LuaValue): Map<String, Any?> = if (v.istable()) map(v.checktable()) else emptyMap()

    private fun map(t: LuaTable): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        var k = LuaValue.NIL
        while (true) {
            val next = t.next(k)
            k = next.arg1()
            if (k.isnil()) break
            out[k.tojstring()] = plain(next.arg(2))
        }
        return out
    }

    /** A Lua value as a network value: a table with keys 1..n is a list, any other table a string-keyed map. */
    private fun plain(v: LuaValue): Any? = when {
        v.isnil() -> null
        v.isboolean() -> v.toboolean()
        v.isint() -> v.toint()
        v.isnumber() -> v.todouble()
        v.istable() && listOf("x", "y", "z").all { v.get(it).isnumber() } ->
            mapOf("x" to v.get("x").todouble(), "y" to v.get("y").todouble(), "z" to v.get("z").todouble())
        v.istable() -> {
            val t = v.checktable()
            val n = t.length()
            if (n > 0 && t.keyCount() == n) (1..n).map { plain(t.get(it)) } else map(t)
        }
        else -> v.tojstring()
    }

    private fun list(items: List<LuaValue>): LuaTable =
        LuaTable().apply { items.forEachIndexed { i, v -> set(i + 1, v) } }

    private fun bool(b: Boolean): LuaValue = LuaBoolean.valueOf(b)

    private fun LuaTable.fn(name: String, body: (Varargs) -> LuaValue) {
        rawset(name, object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs = body(args)
        })
    }
}
