package com.pafoid.skate.engine.scripting.host

import org.joml.Vector3f
import org.joml.Vector4f
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue

/** Table whose x/y/z read and write the vector; [commit] is called with the vector after each write. */
internal fun vectorProxy(v: Vector3f, commit: ((Vector3f) -> Unit)? = null): LuaTable = object : LuaTable() {
    override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
        "x" -> num(v.x)
        "y" -> num(v.y)
        "z" -> num(v.z)
        else -> super.get(key)
    }

    override fun set(key: LuaValue, value: LuaValue) {
        when (key.tojstring()) {
            "x" -> v.x = value.checkdouble().toFloat()
            "y" -> v.y = value.checkdouble().toFloat()
            "z" -> v.z = value.checkdouble().toFloat()
            else -> return super.set(key, value)
        }
        commit?.invoke(v)
    }
}

/** Like [vectorProxy] for an RGBA color: x/y/z/w read and write it, and [commit] stores it after each write. */
internal fun colorProxy(c: Vector4f, commit: (Vector4f) -> Unit): LuaTable = object : LuaTable() {
    override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
        "x" -> num(c.x)
        "y" -> num(c.y)
        "z" -> num(c.z)
        "w" -> num(c.w)
        else -> super.get(key)
    }

    override fun set(key: LuaValue, value: LuaValue) {
        when (key.tojstring()) {
            "x" -> c.x = value.checkdouble().toFloat()
            "y" -> c.y = value.checkdouble().toFloat()
            "z" -> c.z = value.checkdouble().toFloat()
            "w" -> c.w = value.checkdouble().toFloat()
            else -> return super.set(key, value)
        }
        commit(c)
    }
}

internal fun toVector(v: LuaValue): Vector3f =
    Vector3f(v.get("x").checkdouble().toFloat(), v.get("y").checkdouble().toFloat(), v.get("z").checkdouble().toFloat())

/** RGBA from {x, y, z, w}; without `w` it is opaque. */
internal fun toColor(v: LuaValue): Vector4f = Vector4f(toVector(v), v.get("w").optdouble(1.0).toFloat())
