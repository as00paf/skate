package com.pafoid.skate.engine.scripting.host

import org.luaj.vm2.LuaDouble
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction

/** Adds a function called with a dot (`ctx.shop.buy(...)`) that returns what [body] returns. */
internal fun LuaTable.fn(name: String, body: (Varargs) -> LuaValue) {
    rawset(name, object : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = body(args)
    })
}

/** [fn] for a function that returns nothing. */
internal fun LuaTable.action(name: String, body: (Varargs) -> Unit) = fn(name) { a ->
    body(a)
    LuaValue.NIL
}

internal fun Varargs.float(index: Int): Float = checkdouble(index).toFloat()

internal fun num(value: Float): LuaValue = LuaDouble.valueOf(value.toDouble())

/** Lua numbers are doubles: exact up to 2^53. */
internal fun num(value: Long): LuaValue = LuaDouble.valueOf(value.toDouble())
