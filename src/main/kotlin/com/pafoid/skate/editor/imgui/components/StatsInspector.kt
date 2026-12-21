package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.gameplay.stats.StatEntry
import imgui.ImGui

private const val STATS = "component.StatsComponent"
private const val BASE_SPEED = 0.1f

/**
 * StatsComponent inspector: one row per stat (an editable base, or the read-only value of a derived stat) with its
 * final value, bounds and the live modifiers on it. Each edit is one undoable change of the `stats` field; the raw
 * lines stay editable below.
 */
fun StatsComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    val entries = stats.map(StatEntry::parse)
    var edited: List<String>? = null
    entries.forEachIndexed { index, entry ->
        if (entry == null) return@forEachIndexed
        ImGui.pushID(index)
        val value = set.value(entry.name)
        if (entry.derivedFrom.isNotEmpty()) {
            val text = strings.getString("$STATS.derived", entry.derivedFrom, entry.factor, value)
            MImGui.row(entry.name, "stat.${entry.name}") { ImGui.textDisabled(text) }
            Tooltips.showIfPresent(strings, "$STATS.derived.tooltip")
        } else {
            val base = floatArrayOf(entry.base)
            MImGui.row(entry.name, "stat.${entry.name}") {
                if (ImGui.dragFloat("##base", base, BASE_SPEED)) {
                    val changed = entry.copy(base = base[0].coerceIn(entry.min, entry.max))
                    edited = stats.toMutableList().also { it[index] = StatEntry.format(changed) }
                }
                ImGui.sameLine()
                ImGui.textDisabled(strings.getString("stats.inspector.value", value))
            }
            Tooltips.showIfPresent(strings, "$STATS.base.tooltip")
        }
        ImGui.popID()
    }
    modifierRows(engine)
    edited?.let { lines ->
        val field = StatsComponent::class.java.getDeclaredField("stats")
        engine.eventSystem.publish(ComponentFieldAction.Set(this, field, lines.toMutableList()))
    }
    reflectedImgui(engine)
}

private fun StatsComponent.modifierRows(engine: Engine) {
    val strings = engine.stringManager
    val modifiers = set.modifiers
    if (modifiers.isEmpty()) return
    val remaining = set.timedModifiers
    ImGui.separator()
    ImGui.textDisabled(strings.getString("$STATS.modifiers"))
    Tooltips.showIfPresent(strings, "$STATS.modifiers.tooltip")
    modifiers.forEach { m ->
        val left = remaining.firstOrNull { it.first === m }?.second
        val key = if (left == null) "stats.inspector.modifier" else "stats.inspector.modifier.timed"
        val text = if (left == null) {
            strings.getString(key, m.stat, m.op.name, m.amount)
        } else {
            strings.getString(key, m.stat, m.op.name, m.amount, left)
        }
        ImGui.bulletText(text)
    }
}
