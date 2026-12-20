package com.pafoid.skate.engine.gameplay.stats

import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.events.GameplayEvent

enum class StatOp { ADD, PERCENT_ADD, MULTIPLY }

/** Published only when a stat's final value changes. */
data class StatChanged(val owner: Any?, val stat: String, val old: Float, val new: Float) :
    GameplayEvent("stat.changed")

/**
 * A modifier on [stat]. With a [stackKey], applications of the same key stack up to [maxStacks] (each adds [amount];
 * further applications only refresh the duration). A null [duration] is permanent until removed.
 */
data class StatModifier(
    val stat: String,
    val op: StatOp,
    val amount: Float,
    val source: Any? = null,
    val duration: Float? = null,
    val stackKey: String? = null,
    val maxStacks: Int = 1,
)

class StatModifierHandle internal constructor(internal val id: Long)

/**
 * Numeric attributes with base values, modifiers and derived stats.
 * Final = (base + ΣADD) * (1 + ΣPERCENT_ADD) * ΠMULTIPLY, clamped.
 */
class StatSet(
    private val owner: Any? = null,
    private val publish: (Event) -> Unit = {},
) {
    private class Definition(val min: Float, val max: Float, val derive: ((StatSet) -> Float)?)

    private class Active(val id: Long, val modifier: StatModifier, var remaining: Float?)

    private val definitions = HashMap<String, Definition>()
    private val bases = HashMap<String, Float>()
    private val active = ArrayList<Active>()
    private val lastValues = HashMap<String, Float>()
    private var nextId = 1L
    private val computing = ArrayList<String>()

    val names: Set<String> get() = definitions.keys

    fun define(
        name: String,
        base: Float = 0f,
        min: Float = Float.NEGATIVE_INFINITY,
        max: Float = Float.POSITIVE_INFINITY,
        derive: ((StatSet) -> Float)? = null,
    ) {
        require(min <= max) { "Stat $name: min > max" }
        definitions[name] = Definition(min, max, derive)
        bases[name] = base
        if (derive != null && runCatching { value(name) }.isFailure) {
            definitions.remove(name)
            bases.remove(name)
            computing.clear()
            throw IllegalArgumentException("Stat $name: derived stats form a cycle")
        }
        refresh()
    }

    fun base(name: String): Float = definitions[name]?.derive?.invoke(this) ?: bases[name] ?: 0f

    fun setBase(name: String, value: Float) {
        require(name in definitions) { "Unknown stat $name" }
        bases[name] = value
        refresh()
    }

    fun value(name: String): Float {
        val definition = definitions[name] ?: return 0f
        check(name !in computing) { "Stat $name: derived stats form a cycle" }
        computing.add(name)
        try {
            var add = 0f
            var percent = 0f
            var multiply = 1f
            for (entry in active) {
                val m = entry.modifier
                if (m.stat != name) continue
                when (m.op) {
                    StatOp.ADD -> add += m.amount
                    StatOp.PERCENT_ADD -> percent += m.amount
                    StatOp.MULTIPLY -> multiply *= m.amount
                }
            }
            return ((base(name) + add) * (1f + percent) * multiply).coerceIn(definition.min, definition.max)
        } finally {
            computing.remove(name)
        }
    }

    fun addModifier(modifier: StatModifier, remaining: Float? = modifier.duration): StatModifierHandle {
        val key = modifier.stackKey
        if (key != null) {
            val same = active.filter { it.modifier.stat == modifier.stat && it.modifier.stackKey == key }
            if (same.size >= modifier.maxStacks.coerceAtLeast(1)) {
                same.forEach { it.remaining = modifier.duration }
                return StatModifierHandle(same.first().id)
            }
        }
        val entry = Active(nextId++, modifier, remaining)
        active.add(entry)
        refresh()
        return StatModifierHandle(entry.id)
    }

    fun removeModifier(handle: StatModifierHandle): Boolean {
        val removed = active.removeAll { it.id == handle.id }
        if (removed) refresh()
        return removed
    }

    fun removeBySource(source: Any?): Int {
        val before = active.size
        active.removeAll { it.modifier.source == source }
        if (active.size != before) refresh()
        return before - active.size
    }

    val modifiers: List<StatModifier>
        get() = active.map { it.modifier }

    /** The modifiers that will expire, with their remaining seconds. */
    val timedModifiers: List<Pair<StatModifier, Float>>
        get() = active.mapNotNull { e -> e.remaining?.let { e.modifier to it } }

    fun clearTimedModifiers() {
        if (active.removeAll { it.remaining != null }) refresh()
    }

    fun update(dt: Float) {
        var expired = false
        val it = active.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            val left = entry.remaining ?: continue
            entry.remaining = left - dt
            if (left - dt <= 0f) {
                it.remove()
                expired = true
            }
        }
        if (expired) refresh()
    }

    private fun refresh() {
        for (name in definitions.keys) {
            val new = value(name)
            val old = lastValues.put(name, new) ?: if (name in bases) new else 0f
            if (old != new) publish(StatChanged(owner, name, old, new))
        }
    }
}
