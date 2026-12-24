package com.pafoid.skate.engine.gameplay.skills

import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.listeners.GamepadConstants

/** The input actions that use a character's skills. Players can rebind them, and a slot can use any other action. */
object SkillSlots {
    const val PRESET = "skills"
    const val SLOT_1 = "skill.slot1"
    const val SLOT_2 = "skill.slot2"
    const val SLOT_3 = "skill.slot3"
    const val SLOT_4 = "skill.slot4"

    val ids: List<String> = listOf(SLOT_1, SLOT_2, SLOT_3, SLOT_4)

    /** The input action and the skill of an `action=skill` line; null when one is missing. */
    fun parse(line: String): Pair<String, String>? {
        val action = line.substringBefore('=').trim()
        val skill = line.substringAfter('=', "").trim()
        return if (action.isEmpty() || skill.isEmpty()) null else action to skill
    }

    /** [lines] with [skill] in the slot of [action], or without that slot when null. */
    fun assign(lines: List<String>, action: String, skill: String?): List<String> {
        val line = skill?.let { "$action=$it" }
        val index = lines.indexOfFirst { parse(it)?.first == action }
        val others = lines.filterIndexed { i, other -> i == index || parse(other)?.first != action }
        return when {
            index < 0 -> if (line == null) lines else lines + line
            line == null -> others.filterIndexed { i, _ -> i != index }
            else -> others.toMutableList().also { it[index] = line }
        }
    }

    private val defaults: Map<String, List<ActionBinding>> = mapOf(
        SLOT_1 to binding('1', GamepadConstants.BUTTON_DPAD_LEFT),
        SLOT_2 to binding('2', GamepadConstants.BUTTON_DPAD_RIGHT),
        SLOT_3 to binding('3', GamepadConstants.BUTTON_RB),
        SLOT_4 to binding('4', GamepadConstants.BUTTON_RS),
    )

    /** Keys 1 to 4; d-pad left, d-pad right, RB and the right stick button. */
    fun bindDefaults(map: ActionMap) {
        for ((id, bindings) in defaults) {
            if (map.definition(id) == null) {
                map.define(ActionDefinition(id, InputContext.GAMEPLAY, "Skills", defaults = bindings))
            }
        }
    }

    fun register() = ActionPresets.register(PRESET, ::bindDefaults)

    private fun binding(key: Char, button: Int) =
        listOf(ActionBinding.Key(key.code), ActionBinding.GamepadButton(button))
}
