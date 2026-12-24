package com.pafoid.skate.editor.ui.windows.project.skills

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.skills.SkillTree
import imgui.ImGui
import imgui.flag.ImGuiTabItemFlags

class SkillTreeTabs {
    var selected: String? = null
        private set
    private var toOpen: String? = null

    fun select(tree: String) {
        selected = tree
        toOpen = tree
    }

    fun draw(set: SkillSet): SkillTree? {
        if (set.trees.none { it.id == selected }) select(set.trees.first().id)
        if (!ImGui.beginTabBar("##skill_trees")) return null
        for (tree in set.trees) {
            val flags = if (tree.id == toOpen) ImGuiTabItemFlags.SetSelected else 0
            val open = ImGui.beginTabItem("${tree.id}###skill_tree_${tree.id}", flags)
            UiProbe.item("skill_tree_${tree.id}", tree.id, value = if (open) "open" else "closed")
            if (!open) continue
            if (toOpen == null) selected = tree.id
            ImGui.endTabItem()
        }
        toOpen = null
        ImGui.endTabBar()
        return set.trees.first { it.id == selected }
    }
}
