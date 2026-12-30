package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptQuestReward
import com.pafoid.skate.engine.scripting.api.ScriptQuests
import com.pafoid.skate.engine.scripting.api.ScriptSkills
import com.pafoid.skate.engine.scripting.api.ScriptStatModifier
import com.pafoid.skate.engine.scripting.api.ScriptStats
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue

/**
 * `ctx.stats`, `ctx.quests` and `ctx.skills` in Lua, with the Kotlin names and defaults. A stacking modifier is a table
 * with the fields of [ScriptStatModifier]:
 * `addModifier({stat = "strength", op = "add", amount = 1, stackKey = "rage"})`.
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
        fn("rewards") { a ->
            val rewards = LuaTable()
            quests.rewards(a.checkjstring(1)).forEachIndexed { i, r -> rewards.set(i + 1, reward(r)) }
            rewards
        }
        action("onCompleted") { a ->
            val handler = a.checkfunction(1)
            quests.onCompleted { id -> handler.call(LuaValue.valueOf(id)) }
        }
    }

    private fun reward(reward: ScriptQuestReward) = LuaTable().apply {
        set("kind", LuaValue.valueOf(reward.kind))
        set("id", LuaValue.valueOf(reward.id))
        set("amount", LuaValue.valueOf(reward.amount))
    }

    /** `level`, `xp`, `xpToNext` and `points` are read live. */
    fun skills(skills: ScriptSkills): LuaTable = object : LuaTable() {
        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "level" -> LuaValue.valueOf(skills.level)
            "xp" -> num(skills.xp)
            "xpToNext" -> num(skills.xpToNext)
            "points" -> LuaValue.valueOf(skills.points)
            else -> super.get(key)
        }
    }.apply {
        skillTree(skills)
        fn("activate") { a -> LuaValue.valueOf(skills.activate(a.checkjstring(1))) }
        fn("canActivate") { a -> LuaValue.valueOf(skills.canActivate(a.checkjstring(1))) }
        fn("cooldown") { a -> num(skills.cooldown(a.checkjstring(1))) }
        action("setSlot") { a -> skills.setSlot(a.checkjstring(1), a.optjstring(2, "")) }
        fn("of") { a -> unwrap(a.arg(1))?.let { skills(skills.of(it)) } ?: LuaValue.argerror(1, "entity expected") }
        handler("onUnlocked", skills::onUnlocked)
        handler("onActivated", skills::onActivated)
        action("onLevelUp") { a ->
            val handler = a.checkfunction(1)
            skills.onLevelUp { level, points -> handler.call(LuaValue.valueOf(level), LuaValue.valueOf(points)) }
        }
    }

    private fun LuaTable.skillTree(skills: ScriptSkills) {
        fn("rank") { a -> LuaValue.valueOf(skills.rank(a.checkjstring(1))) }
        fn("canUnlock") { a -> LuaValue.valueOf(skills.canUnlock(a.checkjstring(1))) }
        fn("unlock") { a -> LuaValue.valueOf(skills.unlock(a.checkjstring(1))) }
        fn("refund") { a -> LuaValue.valueOf(skills.refund(a.checkjstring(1))) }
        fn("respec") { a -> LuaValue.valueOf(skills.respec(a.optjstring(1, ""))) }
        action("grant") { a -> skills.grant(a.checkjstring(1)) }
        action("addXp") { a -> skills.addXp(a.checklong(1)) }
        action("addPoints") { a -> skills.addPoints(a.checkint(1)) }
    }

    private fun LuaTable.handler(name: String, register: ((String, Int) -> Unit) -> Unit) = action(name) { a ->
        val handler = a.checkfunction(1)
        register { skill, rank -> handler.call(LuaValue.valueOf(skill), LuaValue.valueOf(rank)) }
    }

    private fun modifier(t: LuaTable) = ScriptStatModifier(
        stat = t.get("stat").checkjstring(),
        op = t.get("op").checkjstring(),
        amount = t.get("amount").checkdouble().toFloat(),
        duration = t.get("duration").optdouble(0.0).toFloat(),
        stackKey = t.get("stackKey").optjstring(""),
        maxStacks = t.get("maxStacks").optint(1),
    )
}
