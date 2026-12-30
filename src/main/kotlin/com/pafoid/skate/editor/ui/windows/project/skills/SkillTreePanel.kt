package com.pafoid.skate.editor.ui.windows.project.skills

import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.ui.windows.project.DefinitionFields
import com.pafoid.skate.editor.ui.windows.project.textKey
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.gameplay.skills.LevelCurve
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.skills.SkillTree
import imgui.ImGui

class SkillTreePanel(private val strings: StringManager, private val fields: DefinitionFields) {
    fun tree(set: SkillSet, tree: SkillTree, define: (SkillSet) -> Boolean): String? {
        var renamedTo: String? = null
        fun update(change: SkillTree) {
            if (define(SkillEdits.updateTree(set, tree.id, change)) && change.id != tree.id) renamedTo = change.id
        }
        ImGui.pushID("tree_${tree.id}")
        fields.text("id", tree.id) { update(tree.copy(id = it.trim())) }
        fields.textKey("nameKey", tree.nameKey) { update(tree.copy(nameKey = it.trim())) }
        fields.text("icon", tree.icon) { update(tree.copy(icon = it.trim())) }
        if (strings.tipped(ImGui.button(strings.label("skill_editor.tree.remove")), "skill_editor.tree.remove")) {
            define(SkillEdits.removeTree(set, tree.id))
        }
        ImGui.popID()
        return renamedTo
    }

    fun levels(set: SkillSet, define: (SkillSet) -> Boolean) {
        val levels = set.levels
        fun update(change: LevelCurve) = define(set.copy(levels = change))
        fields.whole("maxLevel", levels.maxLevel) { update(levels.copy(maxLevel = it)) }
        fields.whole("baseXp", levels.baseXp) { update(levels.copy(baseXp = it)) }
        fields.decimal("growth", levels.growth.toFloat()) { update(levels.copy(growth = it.toString().toDouble())) }
        fields.whole("pointsPerLevel", levels.pointsPerLevel) { update(levels.copy(pointsPerLevel = it)) }
        fields.whole("startingPoints", levels.startingPoints) { update(levels.copy(startingPoints = it)) }
        fields.flag("refunds", set.refunds) { define(set.copy(refunds = it)) }
    }
}
