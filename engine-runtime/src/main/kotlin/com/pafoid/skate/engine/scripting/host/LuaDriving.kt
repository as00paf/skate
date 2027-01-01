package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.scripting.api.ScriptDrivingPath
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptVehicleDriver
import org.luaj.vm2.LuaBoolean
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue

internal fun vehicleDriverTable(
    d: ScriptVehicleDriver,
    toLua: (ScriptEntity) -> LuaValue,
    fromLua: (LuaValue) -> ScriptEntity?,
): LuaTable = object : LuaTable() {
    init {
        fn("putBack") { LuaBoolean.valueOf(d.putBack()) }
    }

    override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
        "skill" -> num(d.skill)
        "driving" -> LuaBoolean.valueOf(d.driving)
        "path" -> d.path?.let(toLua) ?: LuaValue.NIL
        "lap" -> LuaValue.valueOf(d.lap)
        "distance" -> num(d.distance)
        else -> super.get(key)
    }

    override fun set(key: LuaValue, value: LuaValue) {
        when (key.tojstring()) {
            "skill" -> d.skill = value.checkdouble().toFloat()
            "driving" -> d.driving = value.checkboolean()
            "path" -> d.path = fromLua(value)
            "lap" -> d.lap = value.checkint()
            else -> super.set(key, value)
        }
    }
}

internal fun drivingPathTable(p: ScriptDrivingPath): LuaTable = object : LuaTable() {
    init {
        fn("distanceAt") { a -> p.distanceAt(toVector(a.arg(1)))?.let { num(it) } ?: LuaValue.NIL }
        fn("pointAt") { a ->
            val point = p.pointAt(a.float(1), a.optdouble(2, 0.0).toFloat())
            point?.let { vectorProxy(it) } ?: LuaValue.NIL
        }
        fn("directionAt") { a ->
            p.directionAt(a.float(1))?.let { vectorProxy(it) } ?: LuaValue.NIL
        }
    }

    override fun get(key: LuaValue): LuaValue =
        if (key.tojstring() == "length") num(p.length) else super.get(key)
}
