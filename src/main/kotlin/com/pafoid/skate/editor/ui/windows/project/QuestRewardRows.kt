package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.gameplay.quests.QuestReward
import com.pafoid.skate.engine.gameplay.skills.SkillRewards
import imgui.ImGui

internal enum class RewardKind(val id: String?) {
    POINTS(SkillRewards.POINTS),
    XP(SkillRewards.XP),
    OTHER(null),
    ;

    fun applied(reward: QuestReward): QuestReward =
        if (this == of(reward)) reward else reward.copy(kind = id ?: OWN_KIND, id = "")

    companion object {
        const val OWN_KIND = "custom"

        fun of(reward: QuestReward): RewardKind = entries.firstOrNull { it.id == reward.kind } ?: OTHER
    }
}

class QuestRewardRows(private val strings: StringManager, private val fields: DefinitionFields) {
    fun draw(rewards: List<QuestReward>, update: (List<QuestReward>) -> Unit) {
        ImGui.separatorText(strings.getString("quests.section.rewards"))
        rewards.forEachIndexed { i, reward ->
            ImGui.pushID(i)
            row(reward) { update(rewards.replaced(i, it)) }
            ImGui.separator()
            ImGui.popID()
        }
        if (strings.button("quests.reward.add")) update(rewards + QuestReward(SkillRewards.POINTS))
    }

    private fun row(reward: QuestReward, update: (QuestReward?) -> Unit) {
        val kind = RewardKind.of(reward)
        fields.choice("reward", kind, RewardKind.entries) { update(it.applied(reward)) }
        if (kind == RewardKind.OTHER) {
            fields.text("reward_kind", reward.kind) { update(reward.copy(kind = it)) }
            fields.text("reward_id", reward.id) { update(reward.copy(id = it)) }
        } else {
            fields.text("reward_profile", reward.id) { update(reward.copy(id = it)) }
        }
        fields.whole("reward_amount", reward.amount, NumberText.from(1)) { update(reward.copy(amount = it)) }
        if (strings.button("quests.reward.remove")) update(null)
    }
}
