package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.gameplay.achievements.AchievementDefinition
import com.pafoid.skate.engine.platform.PlatformSettings
import imgui.ImGui

class AchievementForm(
    private val strings: StringManager,
    private val gameStrings: StringManager,
    private val fields: DefinitionFields,
) {
    fun draw(all: List<AchievementDefinition>, index: Int, define: (List<AchievementDefinition>) -> Unit) {
        val a = all[index]
        fun update(change: AchievementDefinition) = define(all.toMutableList().also { it[index] = change })
        fields.id("id", a.id, all.map { it.id } - a.id) { update(a.copy(id = it)) }
        fields.text("titleKey", a.titleKey) { update(a.copy(titleKey = it)) }
        gameText(a.titleKey)
        fields.text("descriptionKey", a.descriptionKey) { update(a.copy(descriptionKey = it)) }
        gameText(a.descriptionKey)
        fields.whole("goal", a.goal, NumberText.from(1)) { update(a.copy(goal = it)) }
        fields.text("stat", a.stat.orEmpty()) { update(a.copy(stat = it.ifEmpty { null })) }
        fields.whole("points", a.points, NumberText.from(0)) { update(a.copy(points = it)) }
        fields.text("icon", a.icon.orEmpty()) { update(a.copy(icon = it.ifEmpty { null })) }
        fields.flag("hidden", a.hidden) { update(a.copy(hidden = it)) }
        steamLink(a.steamName) { update(a.copy(steamName = it)) }
        actions(all, index, define)
    }

    private fun gameText(key: String) {
        if (gameStrings.hasString(key)) MImGui.wrappedText(gameStrings.getString(key))
    }

    private fun steamLink(linked: String?, commit: (String?) -> Unit) {
        val key = "achievements.field.steamName"
        val names = PlatformSettings.steam.achievements.map { it.id }
        val none = strings.getString("achievements.steam.none")
        MImGui.combo(key, strings.label(key), linked ?: none) {
            if (MImGui.comboItem("$none###steam_none", linked == null)) commit(null)
            names.forEach { if (MImGui.comboItem(it, it == linked)) commit(it) }
            if (names.isEmpty()) ImGui.textDisabled(strings.getString("achievements.steam.empty"))
        }
        fields.tip("steamName")
        if (linked != null && linked !in names) {
            ImGui.pushTextWrapPos(0f)
            MImGui.warningText(strings.getString("achievements.steam.unknown", linked))
            ImGui.popTextWrapPos()
        }
    }

    private fun actions(all: List<AchievementDefinition>, index: Int, define: (List<AchievementDefinition>) -> Unit) {
        if (button("achievements.move_up") && index > 0) {
            define(all.toMutableList().also { it.add(index - 1, it.removeAt(index)) })
        }
        ImGui.sameLine()
        if (button("achievements.move_down") && index < all.lastIndex) {
            define(all.toMutableList().also { it.add(index + 1, it.removeAt(index)) })
        }
        ImGui.sameLine()
        if (button("achievements.remove")) define(all.filterIndexed { i, _ -> i != index })
    }

    private fun button(key: String): Boolean = strings.tipped(ImGui.button(strings.label(key)), key)
}
