package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.scripting.api.ScriptReplay
import com.pafoid.skate.engine.scripting.api.ScriptReplayVideo
import org.luaj.vm2.LuaBoolean
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction

/**
 * `ctx.replay` in Lua: `export([options], [onDone])` with `options` a table of `preset`, `start`, `end`, `hud` and
 * `onProgress`, each optional (`end` is a Lua keyword: write `["end"] = 12`).
 */
internal object LuaReplay {
    fun table(replay: ScriptReplay): LuaTable = object : LuaTable() {
        init {
            fn("open") { LuaBoolean.valueOf(replay.open()) }
            fn("cancel") { LuaBoolean.valueOf(replay.cancel()) }
            fn("export") { a ->
                val options = if (a.arg(1).istable()) a.checktable(1) else LuaTable()
                val onDone = a.arg(if (a.arg(1).isfunction()) 1 else 2).takeIf { it.isfunction() }
                export(replay, options, onDone)
                LuaValue.NIL
            }
        }

        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "isAvailable" -> LuaBoolean.valueOf(replay.isAvailable)
            "canExport" -> LuaBoolean.valueOf(replay.canExport)
            "seconds" -> LuaValue.valueOf(replay.seconds.toDouble())
            "isOpen" -> LuaBoolean.valueOf(replay.isOpen)
            "isExporting" -> LuaBoolean.valueOf(replay.isExporting)
            "presets" -> LuaTable().apply { replay.presets.forEachIndexed { i, p -> set(i + 1, LuaValue.valueOf(p)) } }
            else -> super.get(key)
        }
    }

    private fun export(replay: ScriptReplay, options: LuaTable, onDone: LuaValue?) {
        val onProgress = options.get("onProgress").takeIf { it.isfunction() }
        replay.export(
            preset = options.get("preset").optjstring("share"),
            start = options.get("start").optdouble(0.0).toFloat(),
            end = options.get("end").optdouble(Float.MAX_VALUE.toDouble()).toFloat(),
            hud = options.get("hud").optboolean(false),
            onProgress = { progress, stage ->
                onProgress?.call(LuaValue.valueOf(progress.toDouble()), LuaValue.valueOf(stage))
            },
            onDone = { video -> onDone?.call(result(video)) },
        )
    }

    private fun result(video: ScriptReplayVideo): LuaTable = LuaTable().apply {
        set("ok", LuaBoolean.valueOf(video.ok))
        set("code", LuaValue.valueOf(video.code))
        set("name", LuaValue.valueOf(video.name))
        set("uri", LuaValue.valueOf(video.uri))
        set("neededMegabytes", LuaValue.valueOf(video.neededMegabytes))
        set("freeMegabytes", LuaValue.valueOf(video.freeMegabytes))
    }

    private fun LuaTable.fn(name: String, body: (Varargs) -> LuaValue) {
        rawset(name, object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs = body(args)
        })
    }
}
