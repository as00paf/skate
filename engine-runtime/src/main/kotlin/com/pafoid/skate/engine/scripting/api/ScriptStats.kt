package com.pafoid.skate.engine.scripting.api

/**
 * `ctx.stats`: the attributes (health, speed...) of the script's own entity, from its Stats component. Nothing here
 * throws: an entity without that component, or an undeclared stat, reads 0, ignores writes and logs once.
 */
interface ScriptStats {
    /** The final value of [stat]: base, modifiers and limits applied. */
    fun get(stat: String): Float

    /** The base value of [stat], before modifiers. */
    fun base(stat: String): Float

    fun setBase(stat: String, value: Float)

    /**
     * Applies a modifier of [op] ([ScriptStatOps]) with [amount] to [stat]. [source] names who applied it, for
     * [removeBySource]; a [duration] above 0 expires it after that many seconds.
     */
    fun addModifier(stat: String, op: String, amount: Float, source: String = "", duration: Float = 0f)

    /** Applies [modifier]; applications sharing its stackKey stack up to its maxStacks, more refresh the duration. */
    fun addModifier(modifier: ScriptStatModifier)

    /** Removes every modifier applied with [source]; returns how many. */
    fun removeBySource(source: String): Int

    /** The stats of another [entity], same rules. */
    fun of(entity: ScriptEntity): ScriptStats

    /** Calls [handler] with the stat and its old and new final values whenever one changes, before a script update. */
    fun onChanged(handler: (stat: String, old: Float, new: Float) -> Unit)
}

/** The modifier operations: `(base + ΣADD) * (1 + ΣPERCENT_ADD) * ΠMULTIPLY`. */
object ScriptStatOps {
    const val ADD = "add"
    const val PERCENT_ADD = "percentAdd"
    const val MULTIPLY = "multiply"
}

/** A modifier that stacks: an empty [stackKey] does not stack; the key is also its source. */
class ScriptStatModifier(
    val stat: String,
    val op: String,
    val amount: Float,
    val duration: Float = 0f,
    val stackKey: String = "",
    val maxStacks: Int = 1,
)

/** Engine event scripts receive through [ScriptEvents.on]; [ScriptStats.onChanged] is the typed form. */
object ScriptStatEvents {
    /** A stat's final value changed; the payload is a [ScriptStatChange]. */
    const val CHANGED = "stats.changed"
}

data class ScriptStatChange(val owner: Int, val stat: String, val old: Float, val new: Float)

/** No stats (tests, tools). */
object NoScriptStats : ScriptStats {
    override fun get(stat: String): Float = 0f
    override fun base(stat: String): Float = 0f
    override fun setBase(stat: String, value: Float) = Unit
    override fun addModifier(stat: String, op: String, amount: Float, source: String, duration: Float) = Unit

    override fun addModifier(modifier: ScriptStatModifier) = Unit

    override fun removeBySource(source: String): Int = 0
    override fun of(entity: ScriptEntity): ScriptStats = this
    override fun onChanged(handler: (stat: String, old: Float, new: Float) -> Unit) = Unit
}
