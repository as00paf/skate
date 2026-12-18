package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.scripting.api.ScriptLeaderboardEntry
import com.pafoid.skate.engine.scripting.api.ScriptLeaderboardResult
import com.pafoid.skate.engine.scripting.api.ScriptLeaderboardSubmit
import com.pafoid.skate.engine.scripting.api.ScriptLeaderboards
import org.luaj.vm2.LuaBoolean
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction

/**
 * `ctx.leaderboards` in Lua. `isOnline` and `name` are read live; the optional arguments may be left out before the
 * callback: `submit(board, score, [details], [onDone])`, `top(board, [count], onResult)`,
 * `aroundMe(board, [range], onResult)`, `setName(name, [onDone])`. Results are tables: a page is
 * `{online, entries}` with 1-based `entries` of `{rank, name, score, isMe, details}`, a submit `{ok, online, rank,
 * improved}`.
 */
internal object LuaLeaderboards {
    fun table(lb: ScriptLeaderboards): LuaTable = object : LuaTable() {
        init {
            fn("setName") { a ->
                val onDone = a.arg(2).takeIf { it.isfunction() }
                lb.setName(a.checkjstring(1)) { ok -> onDone?.call(LuaBoolean.valueOf(ok)) }
                LuaValue.NIL
            }
            fn("submit") { a ->
                val hasDetails = a.arg(3).istable()
                val details = if (hasDetails) ints(a.checktable(3)) else emptyList()
                val onDone = a.arg(if (hasDetails || a.arg(3).isnil()) 4 else 3).takeIf { it.isfunction() }
                lb.submit(a.checkjstring(1), a.checkint(2), details) { r -> onDone?.call(submit(r)) }
                LuaValue.NIL
            }
            fn("top") { a ->
                val (count, onResult) = optionalInt(a, DEFAULT_COUNT)
                lb.top(a.checkjstring(1), count) { r -> onResult.call(page(r)) }
                LuaValue.NIL
            }
            fn("aroundMe") { a ->
                val (range, onResult) = optionalInt(a, DEFAULT_RANGE)
                lb.aroundMe(a.checkjstring(1), range) { r -> onResult.call(page(r)) }
                LuaValue.NIL
            }
        }

        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "isOnline" -> LuaBoolean.valueOf(lb.isOnline)
            "name" -> LuaValue.valueOf(lb.name)
            else -> super.get(key)
        }
    }

    /** `(board, n, fn)` or `(board, fn)`: the number (or [default]) and the callback. */
    private fun optionalInt(a: Varargs, default: Int): Pair<Int, LuaValue> =
        if (a.arg(2).isfunction()) default to a.arg(2) else a.checkint(2) to a.checkfunction(3)

    private fun ints(t: LuaTable): List<Int> = (1..t.length()).map { t.get(it).checkint() }

    fun page(r: ScriptLeaderboardResult): LuaTable = LuaTable().apply {
        set("online", LuaBoolean.valueOf(r.online))
        set("entries", LuaTable().also { t -> r.entries.forEachIndexed { i, e -> t.set(i + 1, entry(e)) } })
    }

    private fun entry(e: ScriptLeaderboardEntry): LuaTable = LuaTable().apply {
        set("rank", LuaValue.valueOf(e.rank))
        set("name", LuaValue.valueOf(e.name))
        set("score", LuaValue.valueOf(e.score))
        set("isMe", LuaBoolean.valueOf(e.isMe))
        set("details", LuaTable().also { t -> e.details.forEachIndexed { i, d -> t.set(i + 1, LuaValue.valueOf(d)) } })
    }

    fun submit(r: ScriptLeaderboardSubmit): LuaTable = LuaTable().apply {
        set("ok", LuaBoolean.valueOf(r.ok))
        set("online", LuaBoolean.valueOf(r.online))
        set("rank", LuaValue.valueOf(r.rank))
        set("improved", LuaBoolean.valueOf(r.improved))
    }

    private fun LuaTable.fn(name: String, body: (Varargs) -> LuaValue) {
        rawset(name, object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs = body(args)
        })
    }

    private const val DEFAULT_COUNT = 10
    private const val DEFAULT_RANGE = 4
}
