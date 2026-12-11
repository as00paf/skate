package com.pafoid.skate.editor.ui.windows.input

import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.ActionOrigin

class ActionPresetFilter(private val presets: () -> Map<String, Set<String>>) {
    var selected: String = PRESET_FILTER_ALL
        private set

    fun presetIds(): List<String> = presets().keys.toList()

    fun select(choice: String) {
        selected = if (choice == PRESET_FILTER_ALL || choice == PRESET_FILTER_PROJECT || choice in presets()) choice else PRESET_FILTER_ALL
    }

    fun sync() = select(selected)

    val preset: String? get() = selected.takeUnless { it == PRESET_FILTER_ALL || it == PRESET_FILTER_PROJECT }

    fun includes(definition: ActionDefinition): Boolean = when (selected) {
        PRESET_FILTER_ALL -> true
        PRESET_FILTER_PROJECT -> definition.origin == ActionOrigin.PROJECT
        else -> definition.origin != ActionOrigin.PROJECT && definition.id in presets()[selected].orEmpty()
    }

    fun resetIds(map: ActionMap): List<String> = map.definitions().filter { preset != null && includes(it) }.map { it.id }

    fun presetOf(actionId: String): String? = presets().entries.firstOrNull { actionId in it.value }?.key
}

const val PRESET_FILTER_ALL = ""

/** [ActionPresetFilter] choice: the project's own actions (not a valid preset id). */
const val PRESET_FILTER_PROJECT = "\u0000project"

fun presetLabel(id: String, translate: (String) -> String?): String =
    translate("lbl.keybindings.preset.${id.lowercase()}") ?: id
