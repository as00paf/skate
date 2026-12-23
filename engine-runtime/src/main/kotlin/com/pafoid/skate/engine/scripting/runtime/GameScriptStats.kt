package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.gameplay.stats.StatModifier
import com.pafoid.skate.engine.gameplay.stats.StatOp
import com.pafoid.skate.engine.gameplay.stats.StatSet
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.api.NoScriptStats
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptStatChange
import com.pafoid.skate.engine.scripting.api.ScriptStatEvents
import com.pafoid.skate.engine.scripting.api.ScriptStatModifier
import com.pafoid.skate.engine.scripting.api.ScriptStatOps
import com.pafoid.skate.engine.scripting.api.ScriptStats

/** [ScriptStats] over the Stats component of [target]; [on] registers an event handler owned by the script. */
class GameScriptStats(
    private val target: GameObject,
    private val on: (String, (Any?) -> Unit) -> Unit,
    private val warn: (String) -> Unit,
) : ScriptStats {
    private val warned = HashSet<String>()

    private val set: StatSet?
        get() = target.getComponent<StatsComponent>()?.set
            ?: run {
                if (warned.add("")) warn("'${target.name}' has no Stats component")
                null
            }

    private fun setWith(stat: String): StatSet? {
        val stats = set
        val declared = stats?.takeIf { stat in it.names }
        if (stats != null && declared == null && warned.add(stat)) warn("Unknown stat '$stat' on '${target.name}'")
        return declared
    }

    override fun get(stat: String): Float = setWith(stat)?.value(stat) ?: 0f

    override fun base(stat: String): Float = setWith(stat)?.base(stat) ?: 0f

    override fun setBase(stat: String, value: Float) {
        val stats = setWith(stat) ?: return
        if (value.isFinite()) stats.setBase(stat, value)
    }

    override fun addModifier(stat: String, op: String, amount: Float, source: String, duration: Float) =
        addModifier(ScriptStatModifier(stat, op, amount, duration), source)

    override fun addModifier(modifier: ScriptStatModifier) = addModifier(modifier, modifier.stackKey)

    private fun addModifier(modifier: ScriptStatModifier, source: String) {
        val stats = setWith(modifier.stat)?.takeIf { modifier.amount.isFinite() } ?: return
        val operation = when (modifier.op) {
            ScriptStatOps.ADD -> StatOp.ADD
            ScriptStatOps.PERCENT_ADD -> StatOp.PERCENT_ADD
            ScriptStatOps.MULTIPLY -> StatOp.MULTIPLY
            else -> return warn("Unknown stat operation '${modifier.op}' (add, percentAdd, multiply)")
        }
        stats.addModifier(
            StatModifier(
                modifier.stat, operation, modifier.amount, source,
                modifier.duration.takeIf { it > 0f && it.isFinite() }, modifier.stackKey.ifEmpty { null },
                modifier.maxStacks,
            ),
        )
    }

    override fun removeBySource(source: String): Int = set?.removeBySource(source) ?: 0

    override fun of(entity: ScriptEntity): ScriptStats =
        (entity as? ScriptEntityImpl)?.let { GameScriptStats(it.gameObject, on, warn) } ?: NoScriptStats

    override fun onChanged(handler: (stat: String, old: Float, new: Float) -> Unit) =
        on(ScriptStatEvents.CHANGED) { payload ->
            if (payload is ScriptStatChange && payload.owner == target.uId) {
                handler(payload.stat, payload.old, payload.new)
            }
        }
}
