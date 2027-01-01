package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.scripting.api.ScriptPreload
import org.luaj.vm2.LuaBoolean
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs

/** What `ctx.scene.preload` returns and gives its callback in Lua: fields read live, `failures` from 1. */
internal fun preloadTable(preload: ScriptPreload): LuaTable = object : LuaTable() {
    override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
        "progress" -> num(preload.progress)
        "ready" -> LuaBoolean.valueOf(preload.ready)
        "cancelled" -> LuaBoolean.valueOf(preload.cancelled)
        "failures" -> LuaTable().apply {
            preload.failures.forEachIndexed { i, failure -> set(i + 1, LuaValue.valueOf(failure)) }
        }
        else -> super.get(key)
    }
}

/** The strings of the list at [index]. */
internal fun Varargs.strings(index: Int): List<String> =
    checktable(index).let { list -> (1..list.length()).map { list.get(it).checkjstring() } }
