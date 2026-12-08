package com.pafoid.skate.editor.ui.windows.input

import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.ActionOrigin

/**
 * Key Bindings › Game actions › Preset (INP-18): which actions the list shows. [PRESET_FILTER_ALL] shows everything,
 * [PRESET_FILTER_PROJECT] the project's own actions, any other value is an `ActionPresets` id and shows the actions
 * that preset defines.
 * Pure; [presets] is `ActionPresets.actions()` (preset id to action ids).
 */
class ActionPresetFilter(private val presets: () -> Map<String, Set<String>>) {
    /** [PRESET_FILTER_ALL], [PRESET_FILTER_PROJECT] or a preset id. */
    var selected: String = PRESET_FILTER_ALL
        private set

    /** The preset ids to offer, in registration order. */
    fun presetIds(): List<String> = presets().keys.toList()

    fun select(choice: String) {
        selected = if (choice == PRESET_FILTER_ALL || choice == PRESET_FILTER_PROJECT || choice in presets()) choice else PRESET_FILTER_ALL
    }

    /** Falls back to [PRESET_FILTER_ALL] when the selected preset is gone (unregistered). */
    fun sync() = select(selected)

    /** The selected preset id, or null for [PRESET_FILTER_ALL] and [PRESET_FILTER_PROJECT]. */
    val preset: String? get() = selected.takeUnless { it == PRESET_FILTER_ALL || it == PRESET_FILTER_PROJECT }

    fun includes(definition: ActionDefinition): Boolean = when (selected) {
        PRESET_FILTER_ALL -> true
        PRESET_FILTER_PROJECT -> definition.origin == ActionOrigin.PROJECT
        else -> definition.origin != ActionOrigin.PROJECT && definition.id in presets()[selected].orEmpty()
    }

    /** Ids of [map]'s actions that "Reset preset" restores: the selected preset's code actions present in [map]. */
    fun resetIds(map: ActionMap): List<String> = map.definitions().filter { preset != null && includes(it) }.map { it.id }

    /** The preset that defines the code action [actionId], or null. */
    fun presetOf(actionId: String): String? = presets().entries.firstOrNull { actionId in it.value }?.key
}

/** [ActionPresetFilter] choice: every action. */
const val PRESET_FILTER_ALL = ""

/** [ActionPresetFilter] choice: the project's own actions (not a valid preset id). */
const val PRESET_FILTER_PROJECT = "\u0000project"

/** Label of preset [id]: its `lbl.keybindings.preset.<id>` translation, else the raw id. */
fun presetLabel(id: String, translate: (String) -> String?): String =
    translate("lbl.keybindings.preset.${id.lowercase()}") ?: id
