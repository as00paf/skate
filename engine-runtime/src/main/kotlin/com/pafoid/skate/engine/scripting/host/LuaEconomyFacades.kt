package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.scripting.api.ScriptAchievements
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.api.ScriptCurrency
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptShop
import com.pafoid.skate.engine.scripting.api.ScriptWeapons
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue

/**
 * `ctx.currency`, `ctx.shop`, `ctx.achievements` and `ctx.weapons` in Lua, with the Kotlin names and defaults. A cost
 * is a table (`canAfford({ coins = 5 })`); [wrap] turns an entity into its Lua table.
 */
internal class LuaEconomyFacades(private val wrap: (ScriptEntity) -> LuaValue) {
    fun addTo(ctx: LuaTable, c: ScriptContext) {
        ctx.set("currency", currency(c.currency))
        ctx.set("shop", shop(c.shop))
        ctx.set("achievements", achievements(c.achievements))
        ctx.set("weapons", weapons(c.weapons))
    }

    private fun currency(currency: ScriptCurrency): LuaTable = LuaTable().apply {
        fn("balance") { a -> num(currency.balance(a.checkjstring(1))) }
        fn("add") { a -> num(currency.add(a.checkjstring(1), a.checklong(2))) }
        fn("spend") { a -> LuaValue.valueOf(currency.spend(a.checkjstring(1), a.checklong(2))) }
        fn("canAfford") { a ->
            val table = a.checktable(1)
            val cost = table.keys().associate { it.checkjstring() to table.get(it).checklong() }
            LuaValue.valueOf(currency.canAfford(cost))
        }
        action("onChanged") { a ->
            val handler = a.checkfunction(1)
            currency.onChanged { id, old, new -> handler.call(LuaValue.valueOf(id), num(old), num(new)) }
        }
    }

    private fun shop(shop: ScriptShop): LuaTable = LuaTable().apply {
        fn("buy") { a -> LuaValue.valueOf(shop.buy(a.checkjstring(1), a.checkjstring(2), a.optint(3, 1))) }
        fn("sell") { a -> LuaValue.valueOf(shop.sell(a.checkjstring(1), a.checkjstring(2), a.optint(3, 1))) }
        fn("stock") { a -> LuaValue.valueOf(shop.stock(a.checkjstring(1), a.checkjstring(2))) }
        action("onPurchased") { a ->
            val handler = a.checkfunction(1)
            shop.onPurchased { id, item, quantity ->
                handler.call(LuaValue.valueOf(id), LuaValue.valueOf(item), LuaValue.valueOf(quantity))
            }
        }
    }

    private fun achievements(achievements: ScriptAchievements): LuaTable = LuaTable().apply {
        action("report") { a -> achievements.report(a.checkjstring(1), a.optint(2, 1)) }
        action("unlock") { a -> achievements.unlock(a.checkjstring(1)) }
        fn("progress") { a -> LuaValue.valueOf(achievements.progress(a.checkjstring(1))) }
        fn("goal") { a -> LuaValue.valueOf(achievements.goal(a.checkjstring(1))) }
        fn("isUnlocked") { a -> LuaValue.valueOf(achievements.isUnlocked(a.checkjstring(1))) }
        action("onUnlocked") { a ->
            val handler = a.checkfunction(1)
            achievements.onUnlocked { id -> handler.call(LuaValue.valueOf(id)) }
        }
    }

    /** `active` and `owned` (a 1-based list) are read live. */
    private fun weapons(weapons: ScriptWeapons): LuaTable = object : LuaTable() {
        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "active" -> LuaValue.valueOf(weapons.active)
            "owned" -> LuaTable().apply { weapons.owned.forEachIndexed { i, id -> set(i + 1, LuaValue.valueOf(id)) } }
            else -> super.get(key)
        }
    }.apply {
        fn("has") { a -> LuaValue.valueOf(weapons.has(a.checkjstring(1))) }
        fn("give") { a -> LuaValue.valueOf(weapons.give(a.checkjstring(1), a.optint(2, 0))) }
        action("fire") { a -> weapons.fire(a.optboolean(1, false)) }
        action("releaseFire") { weapons.releaseFire() }
        action("reload") { weapons.reload() }
        action("detonate") { weapons.detonate() }
        fn("switchTo") { a -> LuaValue.valueOf(weapons.switchTo(a.checkjstring(1))) }
        fn("ammo") { a ->
            val ammo = weapons.ammo(a.optjstring(1, ""))
            LuaTable().apply {
                set("magazine", LuaValue.valueOf(ammo.magazine))
                set("reserve", LuaValue.valueOf(ammo.reserve))
            }
        }
        action("onFired") { a ->
            val handler = a.checkfunction(1)
            weapons.onFired { id -> handler.call(LuaValue.valueOf(id)) }
        }
        action("onHit") { a ->
            val handler = a.checkfunction(1)
            weapons.onHit { id, target, damage -> handler.call(LuaValue.valueOf(id), wrap(target), num(damage)) }
        }
    }
}
