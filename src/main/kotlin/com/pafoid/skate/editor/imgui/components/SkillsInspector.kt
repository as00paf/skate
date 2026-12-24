package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.ui.actions.ComponentEdits
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.gameplay.skills.SkillSlots
import com.pafoid.skate.engine.gameplay.skills.SkillsComponent
import imgui.ImGui

private const val SKILLS = "component.SkillsComponent"

fun SkillsComponent.imgui(engine: Engine) {
    val skills = engine.skills.set.skills
    slotRows(engine, skills.filter { it.active != null }.map { it.id })
    grantedList(engine, skills.map { it.id })
    reflectedImgui(engine, skip = setOf("granted"))
}

private fun SkillsComponent.slotRows(engine: Engine, usable: List<String>) {
    val strings = engine.stringManager
    val filled = slots.mapNotNull(SkillSlots::parse).toMap()
    (SkillSlots.ids + (filled.keys - SkillSlots.ids.toSet())).forEach { action ->
        val current = filled[action]
        val names = engine.gameStrings
        val label = "action.$action".let { if (names.hasString(it)) names.getString(it) else action }
        val none = strings.getString("$SKILLS.slot.none")
        var picked: String? = current
        val key = "slot.$action"
        MImGui.row(label, key, key = key) {
            MImGui.combo(key, "##slot", current ?: none) {
                if (MImGui.comboItem("$none###none", current == null)) picked = null
                usable.forEach { if (MImGui.comboItem(it, it == current)) picked = it }
            }
        }
        Tooltips.showIfPresent(strings, "$SKILLS.slot.tooltip")
        if (current != null && current !in usable) {
            ImGui.textColored(1f, 0.6f, 0.2f, 1f, strings.getString("$SKILLS.slot.unusable", current))
        }
        if (picked != current) set("slots", SkillSlots.assign(slots, action, picked))
    }
}

private fun SkillsComponent.grantedList(engine: Engine, defined: List<String>) {
    val strings = engine.stringManager
    val picker = StringListEditor.ItemPicker { id, _, value, onPick ->
        ImGui.setNextItemWidth(-1f)
        val key = "skill.$id"
        MImGui.combo(key, "##$key", strings.getString("$SKILLS.granted.pick")) {
            defined.forEach { if (MImGui.comboItem("$it##$id.$it", it == value)) onPick(it) }
        }
        if (value.isNotEmpty() && value !in defined) {
            ImGui.textColored(1f, 0.6f, 0.2f, 1f, strings.getString("$SKILLS.granted.missing", value))
        }
    }
    val label = strings.getString("$SKILLS.granted")
    StringListEditor.draw(engine, "skills.granted", label, "$SKILLS.granted.tooltip", granted.toList(), picker)
        ?.let { set("granted", it) }
}

private fun SkillsComponent.set(field: String, lines: List<String>) {
    ComponentEdits.set(this, SkillsComponent::class.java.getDeclaredField(field), lines.toMutableList())
}
