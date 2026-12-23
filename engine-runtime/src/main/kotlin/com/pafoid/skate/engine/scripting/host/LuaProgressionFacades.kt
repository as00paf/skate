package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptQuests
import com.pafoid.skate.engine.scripting.api.ScriptStatModifier
import com.pafoid.skate.engine.scripting.api.ScriptStats
import org.luaj.vm2.LuaDouble
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction

/**
 * `ctx.stats` and `ctx.quests` in Lua, with the Kotlin names and defaults. A stacking modifier is a table with the
 * fields of [ScriptStatModifier]: `addModifier({stat = "strength", op = "add", amount = 1, stackKey = "rage"})`.
 * [unwrap] turns an entity table back into its entity.
 */
internal class LuaProgressionFacades(private val unwrap: (LuaValue) -> ScriptEntity?) {
    fun stats(stats: ScriptStats): LuaTable = LuaTable().apply {
        fn("get") { a -> num(stats.get(a.checkjstring(1))) }
        fn("base") { a -> num(stats.base(a.checkjstring(1))) }
        action("setBase") { a -> stats.setBase(a.checkjstring(1), a.float(2)) }
        action("addModifier") { a ->
            if (a.arg(1).istable()) {
                stats.addModifier(modifier(a.checktable(1)))
            } else {
                val duration = a.optdouble(5, 0.0).toFloat()
                stats.addModifier(a.checkjstring(1), a.checkjstring(2), a.float(3), a.optjstring(4, ""), duration)
            }
        }
        fn("removeBySource") { a -> LuaValue.valueOf(stats.removeBySource(a.checkjstring(1))) }
        fn("of") { a -> unwrap(a.arg(1))?.let { stats(stats.of(it)) } ?: LuaValue.argerror(1, "entity expected") }
        action("onChanged") { a ->
            val handler = a.checkfunction(1)
            stats.onChanged { stat, old, new -> handler.call(LuaValue.valueOf(stat), num(old), num(new)) }
        }
    }

    fun quests(quests: ScriptQuests): LuaTable = LuaTable().apply {
        action("start") { a -> quests.start(a.checkjstring(1)) }
        action("report") { a -> quests.report(a.checkjstring(1), a.checkjstring(2), a.optint(3, 1)) }
        action("complete") { a -> quests.complete(a.checkjstring(1), a.checkjstring(2)) }
        action("fail") { a -> quests.fail(a.checkjstring(1)) }
        fn("state") { a -> LuaValue.valueOf(quests.state(a.checkjstring(1))) }
        fn("progress") { a -> LuaValue.valueOf(quests.progress(a.checkjstring(1), a.checkjstring(2))) }
        action("onCompleted") { a ->
            val handler = a.checkfunction(1)
            quests.onCompleted { id -> handler.call(LuaValue.valueOf(id)) }
        }
    }

    private fun modifier(t: LuaTable) = ScriptStatModifier(
        stat = t.get("stat").checkjstring(),
        op = t.get("op").checkjstring(),
        amount = t.get("amount").checkdouble().toFloat(),
        duration = t.get("duration").optdouble(0.0).toFloat(),
        stackKey = t.get("stackKey").optjstring(""),
        maxStacks = t.get("maxStacks").optint(1),
    )

    private fun Varargs.float(index: Int): Float = checkdouble(index).toFloat()

    private fun num(value: Float): LuaValue = LuaDouble.valueOf(value.toDouble())

    private fun LuaTable.action(name: String, body: (Varargs) -> Unit) = fn(name) { a ->
        body(a)
        LuaValue.NIL
    }

    private fun LuaTable.fn(name: String, body: (Varargs) -> LuaValue) {
        rawset(name, object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs = body(args)
        })
    }
}
