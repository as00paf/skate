package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.gameplay.stats.StatEntry
import com.pafoid.skate.engine.gameplay.stats.StatSet
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.jvm.Transient as JvmTransient

/**
 * The object's attributes: [stats] are [StatEntry.parse] lines (definitions and base values); [set] holds the live
 * modifiers, and is built again, without them, after the lines change.
 */
@Serializable
class StatsComponent(val stats: MutableList<String> = mutableListOf()) : Component() {

    @Transient
    @JvmTransient
    var publisher: (Event) -> Unit = {}

    @Transient
    @JvmTransient
    private var live: StatSet? = null

    @Transient
    @JvmTransient
    private var builtFrom: List<String> = emptyList()

    val set: StatSet
        get() = live?.takeIf { builtFrom == stats } ?: build().also {
            live = it
            builtFrom = stats.toList()
        }

    private fun build(): StatSet {
        val set = StatSet(owner = gameObject) { publisher(it) }
        val entries = stats.mapNotNull(StatEntry::parse)
        entries.filter { it.derivedFrom.isEmpty() }.forEach { set.define(it.name, it.base, it.min, it.max) }
        entries.filter { it.derivedFrom.isNotEmpty() }.forEach { entry ->
            val from = entry.derivedFrom
            runCatching { set.define(entry.name, 0f, entry.min, entry.max) { it.value(from) * entry.factor } }
        }
        return set
    }

    override fun reset() {
        live = null
    }
}
