package com.pafoid.skate.engine.gameplay.skills

import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.StatsComponent
import kotlinx.serialization.Serializable

/**
 * Gives an object the skills of a profile: passive ones raise the stats of its [StatsComponent], active ones are used
 * through [slots] or [SkillsSystem.activate].
 */
@Serializable
class SkillsComponent(
    /** The [SkillService] profile it plays. Blank: progress of its own, which ends with the scene and is not saved. */
    var profile: String = DEFAULT_SKILL_PROFILE,
    /** Skills it starts with: the first rank, for free. */
    val granted: MutableList<String> = mutableListOf(),
    /** `action=skill` lines, such as `skill.slot1=dash`: what each slot holds until the player changes it. */
    val slots: MutableList<String> = mutableListOf(),
) : Component() {

    /** The name of its progress in [SkillService]. */
    val profileName: String get() = profile.trim().ifEmpty { "$PRIVATE_SKILL_PROFILE$uId" }

    /**
     * The skill in each slot by input action: the [slots] lines, then the choices kept in [progress]. Empty slots are
     * left out.
     */
    fun slotSkills(progress: SkillProgress): Map<String, String> =
        (slots.mapNotNull(::parseSlot).toMap() + progress.slots).filterValues { it.isNotEmpty() }

    private fun parseSlot(line: String): Pair<String, String>? {
        val action = line.substringBefore('=').trim()
        val skill = line.substringAfter('=', "").trim()
        return if (action.isEmpty() || skill.isEmpty()) null else action to skill
    }
}
