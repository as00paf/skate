package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.operations.GameDataIds
import com.pafoid.skate.editor.operations.GameIdKind
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiComboFlags
import imgui.flag.ImGuiFocusedFlags
import java.io.File

internal class IdChoices(
    private val unknownKey: String,
    val optional: Boolean = false,
    private val load: () -> Collection<String>,
) {
    private var known: Set<String>? = null

    val ids: List<String> get() = known.orEmpty().sorted()

    fun refresh() {
        known = loadedOrNull()
    }

    @Suppress("SwallowedException")
    private fun loadedOrNull(): Set<String>? = try {
        load().toSet()
    } catch (e: OpFailure) {
        null
    }

    fun problem(strings: StringManager, id: String): String? {
        val fine = known?.contains(id) ?: true || (optional && id.isEmpty())
        return if (fine) null else strings.getString(unknownKey, id)
    }

    companion object {
        fun items(ids: GameDataIds, optional: Boolean = false) =
            IdChoices("definitions.unknown.item", optional) { ids.of(GameIdKind.ITEM) }

        fun currencies(ids: GameDataIds) = IdChoices("definitions.unknown.currency") { ids.of(GameIdKind.CURRENCY) }

        fun prefabs(ids: GameDataIds) = IdChoices("definitions.unknown.prefab", true) { ids.of(GameIdKind.PREFAB) }
    }
}

internal class ChoiceRefresh(private val ids: GameDataIds, private vararg val choices: IdChoices) {
    private var project: File? = null
    private var focused = false

    fun update() {
        val before = project to focused
        project = ids.project
        focused = ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows)
        if (project != before.first || (focused && !before.second)) choices.forEach(IdChoices::refresh)
    }
}

internal class IdPicker(
    private val strings: StringManager,
    private val choices: IdChoices,
    private val picked: Collection<String>,
    private val textFor: (String) -> String = { it },
) {
    fun draw(key: String, commit: (String) -> Unit) {
        MImGui.combo("$key.pick", "###$key.pick", "", ImGuiComboFlags.NoPreview) {
            if (ImGui.isWindowAppearing()) choices.refresh()
            if (choices.optional) {
                val none = "${strings.getString("definitions.pick.none")}###none"
                if (MImGui.comboItem(none, "" in picked)) commit(textFor(""))
            }
            val ids = choices.ids
            if (ids.isEmpty()) ImGui.textDisabled(strings.getString("definitions.pick.empty"))
            for (id in ids) if (MImGui.comboItem(id, id in picked)) commit(textFor(id))
        }
        Tooltips.showIfPresent(strings, "definitions.pick.tooltip")
    }
}

internal fun DefinitionFields.reference(
    field: String,
    value: String,
    choices: IdChoices,
    problem: (String) -> String? = { null },
    commit: (String) -> Unit,
) {
    val picker = IdPicker(strings, choices, listOf(value))
    val refused = checkedText(
        field, value, { typed ->
            choices.refresh()
            choices.problem(strings, typed) ?: problem(typed)
        },
        picker,
        commit = commit,
    )
    if (!refused) unknown(field, value, choices)
}

internal fun DefinitionFields.unknown(field: String, id: String, choices: IdChoices) {
    choices.problem(strings, id)?.let { fieldWarning("$area.field.$field.unknown", it) }
}
