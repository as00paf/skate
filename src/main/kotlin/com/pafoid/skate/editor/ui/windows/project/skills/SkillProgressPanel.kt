package com.pafoid.skate.editor.ui.windows.project.skills

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.SkillOps
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.windows.project.DefinitionFields
import com.pafoid.skate.editor.ui.windows.project.NumberText
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.gameplay.skills.DEFAULT_SKILL_PROFILE
import com.pafoid.skate.engine.gameplay.skills.PRIVATE_SKILL_PROFILE
import com.pafoid.skate.engine.gameplay.skills.SkillDefinition
import com.pafoid.skate.engine.gameplay.skills.SkillRefusal
import com.pafoid.skate.engine.gameplay.skills.SkillService
import imgui.ImGui

internal fun statusKey(refusal: SkillRefusal?): String =
    if (refusal == null) "skill_editor.unlockable" else "skill_editor.refusal.${SkillOps.codeOf(refusal)}"

class SkillProgressPanel(private val strings: StringManager, private val fields: DefinitionFields) {
    var profile = DEFAULT_SKILL_PROFILE
        private set
    private var amount = DEFAULT_AMOUNT

    fun draw(service: SkillService, skill: SkillDefinition?) {
        fields.checkedText("profile", profile, ::profileProblem) { profile = it }
        val progress = service.progress(profile)
        val shown = if (progress.xpToNext > 0) "skill_editor.progress.leveling" else "skill_editor.progress"
        MImGui.wrappedText(
            strings.getString(shown, progress.level, progress.points, progress.xp, progress.xp + progress.xpToNext),
        )
        fields.whole("amount", amount, NumberText.from(1)) { amount = it }
        ImGui.beginDisabled(progress.xpToNext == 0L)
        if (action("skill_editor.give_xp")) EditorViews.run(SkillOps.grant, SkillOps.GrantArgs(profile, xp = amount))
        ImGui.endDisabled()
        if (nextAction("skill_editor.give_points")) {
            EditorViews.run(SkillOps.grant, SkillOps.GrantArgs(profile, points = amount))
        }
        if (nextAction("skill_editor.reset")) EditorViews.run(SkillOps.reset, profile)
        if (skill != null) ranks(service, skill)
    }

    private fun profileProblem(name: String): String? {
        val refused = name.isEmpty() || name.startsWith(PRIVATE_SKILL_PROFILE)
        return if (refused) strings.getString("skill_editor.profile.refused", PRIVATE_SKILL_PROFILE) else null
    }

    private fun ranks(service: SkillService, skill: SkillDefinition) {
        ImGui.separatorText(skill.id)
        val refusal = service.canUnlock(profile, skill.id)
        MImGui.wrappedText(strings.getString(statusKey(refusal)))
        val target = SkillOps.SkillArgs(skill.id, profile)
        ImGui.beginDisabled(refusal != null)
        if (action("skill_editor.unlock")) EditorViews.run(SkillOps.unlock, target)
        ImGui.endDisabled()
        MImGui.sameLineIfFits(MImGui.buttonWidth(strings.getString("skill_editor.refund")))
        ImGui.beginDisabled(!service.canRefund(profile, skill.id))
        if (action("skill_editor.refund")) EditorViews.run(SkillOps.refund, target)
        ImGui.endDisabled()
        MImGui.sameLineIfFits(MImGui.buttonWidth(strings.getString("skill_editor.give_rank")))
        ImGui.beginDisabled(service.progress(profile).rank(skill.id) >= skill.maxRank)
        if (action("skill_editor.give_rank")) {
            EditorViews.run(SkillOps.grant, SkillOps.GrantArgs(profile, skill = skill.id))
        }
        ImGui.endDisabled()
    }

    private fun nextAction(key: String): Boolean {
        MImGui.sameLineIfFits(MImGui.buttonWidth(strings.getString(key)))
        return action(key)
    }

    private fun action(key: String): Boolean = strings.tipped(ImGui.button(strings.label(key)), key)

    private companion object {
        const val DEFAULT_AMOUNT = 100
    }
}
