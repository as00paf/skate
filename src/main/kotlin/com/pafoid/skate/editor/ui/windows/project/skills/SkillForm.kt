package com.pafoid.skate.editor.ui.windows.project.skills

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.SkillOps
import com.pafoid.skate.editor.ui.windows.project.DefinitionFields
import com.pafoid.skate.editor.ui.windows.project.id
import com.pafoid.skate.editor.ui.windows.project.textKey
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.gameplay.skills.ActiveSkill
import com.pafoid.skate.engine.gameplay.skills.SkillDefinition
import com.pafoid.skate.engine.gameplay.skills.SkillModifier
import com.pafoid.skate.engine.gameplay.skills.SkillRequirement
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.stats.BuiltInStats
import com.pafoid.skate.engine.gameplay.stats.StatOp
import imgui.ImGui

class SkillForm(private val strings: StringManager, private val fields: DefinitionFields) {
    fun draw(set: SkillSet, skill: SkillDefinition, renamed: (String) -> Unit, update: (SkillDefinition) -> Unit) {
        ImGui.pushID(skill.id)
        fields.id("id", skill.id, set.skills.map { it.id } - skill.id) {
            val result = fields.refusals.submit(SkillOps.rename, SkillOps.RenameArgs(skill.id, it))
            if (result is OpResult.Ok) renamed(it)
        }
        identity(set, skill, update)
        ImGui.separatorText(strings.getString("skill_editor.section.unlock"))
        unlocking(skill, update)
        requirements(set, skill, update)
        exclusions(set, skill, update)
        ImGui.separatorText(strings.getString("skill_editor.section.bonuses"))
        modifiers("bonus", skill.modifiers) { update(skill.copy(modifiers = it)) }
        ImGui.separatorText(strings.getString("skill_editor.section.active"))
        fields.flag("active", skill.active != null) { update(skill.copy(active = if (it) ActiveSkill() else null)) }
        skill.active?.let { active -> use(active) { update(skill.copy(active = it)) } }
        ImGui.popID()
    }

    private fun identity(set: SkillSet, skill: SkillDefinition, update: (SkillDefinition) -> Unit) {
        fields.textKey("nameKey", skill.nameKey) { update(skill.copy(nameKey = it.trim())) }
        fields.textKey("descriptionKey", skill.descriptionKey) { update(skill.copy(descriptionKey = it.trim())) }
        fields.text("icon", skill.icon) { update(skill.copy(icon = it.trim())) }
        if (set.trees.size > 1) {
            val key = "skill_editor.field.tree"
            MImGui.combo(key, strings.label(key), skill.tree) {
                set.trees.forEach { tree ->
                    if (MImGui.comboItem(tree.id, tree.id == skill.tree)) update(skill.copy(tree = tree.id))
                }
            }
            fields.tip("tree")
        }
        fields.whole("column", skill.column) { update(skill.copy(column = it)) }
        fields.whole("row", skill.row) { update(skill.copy(row = it)) }
        fields.flag("hidden", skill.hidden) { update(skill.copy(hidden = it)) }
    }

    private fun unlocking(skill: SkillDefinition, update: (SkillDefinition) -> Unit) {
        fields.whole("maxRank", skill.maxRank) { update(skill.copy(maxRank = it)) }
        fields.whole("cost", skill.cost) { update(skill.copy(cost = it)) }
        fields.whole("requiresLevel", skill.requiresLevel) { update(skill.copy(requiresLevel = it)) }
        fields.text("requiresQuests", skill.requiresQuests.joinToString(", ")) { text ->
            update(skill.copy(requiresQuests = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }))
        }
    }

    private fun requirements(set: SkillSet, skill: SkillDefinition, update: (SkillDefinition) -> Unit) {
        skill.requires.forEachIndexed { i, requirement ->
            ImGui.pushID("require_$i")
            ImGui.alignTextToFramePadding()
            ImGui.textUnformatted(strings.getString("skill_editor.required", requirement.skill))
            if (remove()) update(skill.copy(requires = skill.requires.replaced(i, null)))
            if (set.skills.any { it.id == requirement.skill && it.maxRank > 1 }) {
                fields.whole("requiredRank", requirement.rank) {
                    update(skill.copy(requires = skill.requires.replaced(i, requirement.copy(rank = it))))
                }
            }
            ImGui.popID()
        }
        picker("addRequirement", SkillEdits.requirable(set, skill)) {
            update(skill.copy(requires = skill.requires + SkillRequirement(it)))
        }
        if (skill.requires.size > 1) {
            fields.flag("requiresAny", skill.requiresAny) { update(skill.copy(requiresAny = it)) }
        }
    }

    private fun exclusions(set: SkillSet, skill: SkillDefinition, update: (SkillDefinition) -> Unit) {
        skill.excludes.forEachIndexed { i, excluded ->
            ImGui.pushID("exclude_$i")
            ImGui.alignTextToFramePadding()
            ImGui.textUnformatted(strings.getString("skill_editor.excluded", excluded))
            if (remove()) update(skill.copy(excludes = skill.excludes.replaced(i, null)))
            ImGui.popID()
        }
        picker("addExclusion", SkillEdits.excludable(set, skill)) { update(skill.copy(excludes = skill.excludes + it)) }
    }

    private fun use(active: ActiveSkill, update: (ActiveSkill) -> Unit) {
        fields.decimal("cooldown", active.cooldown) { update(active.copy(cooldown = it)) }
        fields.text("costStat", active.costStat) { update(active.copy(costStat = it.trim())) }
        fields.decimal("costAmount", active.costAmount) { update(active.copy(costAmount = it)) }
        fields.decimal("duration", active.duration) { update(active.copy(duration = it)) }
        modifiers("timed", active.modifiers) { update(active.copy(modifiers = it)) }
    }

    private fun modifiers(id: String, modifiers: List<SkillModifier>, update: (List<SkillModifier>) -> Unit) {
        ImGui.pushID(id)
        modifiers.forEachIndexed { i, modifier ->
            ImGui.pushID(i)
            fun change(modifier: SkillModifier) = update(modifiers.replaced(i, modifier))
            fields.text("modifier.stat", modifier.stat) { change(modifier.copy(stat = it.trim())) }
            fields.choice("modifier.op", modifier.op, StatOp.entries) { change(modifier.copy(op = it)) }
            fields.decimal("modifier.amount", modifier.amount) { change(modifier.copy(amount = it)) }
            if (remove()) update(modifiers.replaced(i, null))
            ImGui.popID()
        }
        if (strings.tipped(ImGui.button(strings.label("skill_editor.modifier.add")), "skill_editor.modifier.add")) {
            update(modifiers + SkillModifier(BuiltInStats.MOVE_SPEED, StatOp.ADD, 0f))
        }
        ImGui.popID()
    }

    private fun picker(field: String, ids: List<String>, pick: (String) -> Unit) {
        if (ids.isEmpty()) return
        val key = "skill_editor.field.$field"
        MImGui.combo(key, strings.label(key), strings.getString("skill_editor.pick")) {
            ids.forEach { if (MImGui.comboItem(it, false)) pick(it) }
        }
        fields.tip(field)
    }

    private fun remove(): Boolean {
        ImGui.sameLine()
        return strings.tipped(ImGui.button(strings.label("skill_editor.remove")), "skill_editor.remove")
    }

    private fun <T> List<T>.replaced(index: Int, value: T?): List<T> =
        toMutableList().also { if (value == null) it.removeAt(index) else it[index] = value }
}
