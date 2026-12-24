package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.scripting.api.ScriptBinding
import com.pafoid.skate.engine.scripting.api.ScriptControl
import com.pafoid.skate.engine.scripting.api.ScriptControlConflicts
import com.pafoid.skate.engine.scripting.api.ScriptControlDevices
import com.pafoid.skate.engine.scripting.api.ScriptControls
import org.luaj.vm2.LuaBoolean
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction

internal object LuaControls {
    fun table(controls: ScriptControls): LuaTable = object : LuaTable() {
        init {
            fn("action") { a -> controls.action(a.checkjstring(1))?.let(::control) ?: LuaValue.NIL }
            fn("listen") { a ->
                val onDone = a.checkfunction(a.narg())
                val device = if (a.narg() > 1) a.checkjstring(1) else ScriptControlDevices.ANY
                val timeout = if (a.narg() > 2) a.checkdouble(2).toFloat() else 0f
                bool(controls.listen(device, timeout) { b -> onDone.call(b?.let(::binding) ?: LuaValue.NIL) })
            }
            fn("cancel") {
                controls.cancel()
                LuaValue.NIL
            }
            fn("conflicts") { a ->
                list(controls.conflicts(a.checkjstring(1), a.checkjstring(2)).map { LuaValue.valueOf(it) })
            }
            fn("rebind") { a ->
                val onConflict = a.optjstring(3, ScriptControlConflicts.REJECT)
                bool(controls.rebind(a.checkjstring(1), a.checkjstring(2), onConflict, a.optint(4, -1)))
            }
            fn("add") { a ->
                val onConflict = a.optjstring(3, ScriptControlConflicts.REJECT)
                val scale = a.optdouble(4, 1.0).toFloat()
                bool(controls.add(a.checkjstring(1), a.checkjstring(2), onConflict, scale))
            }
            fn("remove") { a -> bool(controls.remove(a.checkjstring(1), a.checkint(2))) }
            fn("reset") { a -> bool(controls.reset(a.checkjstring(1))) }
            fn("resetAll") {
                controls.resetAll()
                LuaValue.NIL
            }
        }

        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "actions" -> list(controls.actions.map(::control))
            "listening" -> bool(controls.listening)
            else -> super.get(key)
        }
    }

    private fun control(c: ScriptControl): LuaTable = LuaTable().apply {
        set("id", LuaValue.valueOf(c.id))
        set("name", LuaValue.valueOf(c.name))
        set("context", LuaValue.valueOf(c.context))
        set("category", LuaValue.valueOf(c.category))
        set("project", bool(c.project))
        set("changed", bool(c.changed))
        set("bindings", list(c.bindings.map(::binding)))
    }

    private fun binding(b: ScriptBinding): LuaTable = LuaTable().apply {
        set("code", LuaValue.valueOf(b.code))
        set("device", LuaValue.valueOf(b.device))
        set("name", LuaValue.valueOf(b.name))
        set("scale", LuaValue.valueOf(b.scale.toDouble()))
    }

    private fun bool(value: Boolean): LuaValue = LuaBoolean.valueOf(value)

    private fun list(items: List<LuaValue>): LuaTable =
        LuaTable().apply { items.forEachIndexed { i, v -> set(i + 1, v) } }

    private fun LuaTable.fn(name: String, body: (Varargs) -> LuaValue) {
        rawset(name, object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs = body(args)
        })
    }
}
