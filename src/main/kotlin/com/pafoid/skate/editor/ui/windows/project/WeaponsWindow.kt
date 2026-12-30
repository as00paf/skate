package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.GameDataIds
import com.pafoid.skate.editor.operations.WeaponOps
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import imgui.ImGui
import imgui.flag.ImGuiCond
import kotlinx.serialization.json.Json

class WeaponsWindow(
    engine: Engine,
    ids: GameDataIds,
    private val hasProject: () -> Boolean = { true },
    private val library: () -> WeaponLibrary,
) : EditorWindow(NAME) {
    private val strings = engine.stringManager
    private val fields = DefinitionFields(strings, engine.gameStrings, "weapons")
    private val rowFields = WeaponFields(fields, IdChoices.items(ids, optional = true), IdChoices.prefabs(ids))
    private val refresh = ChoiceRefresh(ids, rowFields.items, rowFields.prefabs)

    override val icon: String = Icons.GUN
    override val relatedWindows: List<String> = listOf("window.currencies", "window.console")

    override fun imgui() {
        ImGui.setNextWindowSize(FIRST_WIDTH, FIRST_HEIGHT, ImGuiCond.FirstUseEver)
        if (beginWindow(strings)) {
            header(strings)
            if (!hasProject()) EmptyState.noProject(strings) else content(library().all)
        }
        ImGui.end()
    }

    private fun content(definitions: List<WeaponDefinition>) {
        refresh.update()
        fields.refusals.showFailure("weapons")
        if (strings.tipped(ImGui.button(strings.label("weapons.add")), "weapons.add")) {
            define(definitions + WeaponDefaults.weapon(definitions))
        }
        if (definitions.isEmpty()) {
            ImGui.textDisabled(strings.getString("weapons.empty"))
            return
        }
        definitions.forEachIndexed { index, definition ->
            val key = "weapon_$index"
            if (MImGui.collapsingHeader(key, "${definition.id}###$key")) {
                ImGui.pushID(index)
                body(definitions, index, definition)
                ImGui.popID()
            }
        }
    }

    private fun body(all: List<WeaponDefinition>, index: Int, w: WeaponDefinition) {
        fun update(change: WeaponDefinition) = define(all.toMutableList().also { it[index] = change })
        fields.id("id", w.id, all.map { it.id } - w.id) {
            fields.refusals.submit(WeaponOps.rename, WeaponOps.RenameArgs(w.id, it))
        }
        for (section in WeaponRows.sections) {
            val rows = section.rowsFor(w)
            if (rows.isEmpty()) continue
            section.titleKey?.let { ImGui.separatorText(strings.getString(it)) }
            for (row in rows) {
                row.draw(rowFields, w, ::update)
                if (row.path == "weaponClass") slot(w)
            }
        }
        actions(all, index)
    }

    private fun slot(w: WeaponDefinition) {
        val key = "weapons.slot"
        ImGui.textDisabled(strings.getString(key, strings.getString("$key.${w.weaponClass.slot.name}")))
        Tooltips.show(strings, Tooltips.keyFor(key))
    }

    private fun actions(all: List<WeaponDefinition>, index: Int) {
        if (strings.tipped(ImGui.button(strings.label("weapons.move_up")), "weapons.move_up") && index > 0) {
            define(all.toMutableList().also { it.add(index - 1, it.removeAt(index)) })
        }
        ImGui.sameLine()
        val down = strings.tipped(ImGui.button(strings.label("weapons.move_down")), "weapons.move_down")
        if (down && index < all.lastIndex) define(all.toMutableList().also { it.add(index + 1, it.removeAt(index)) })
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("weapons.remove")), "weapons.remove")) {
            define(all.filterIndexed { i, _ -> i != index })
        }
    }

    internal fun define(weapons: List<WeaponDefinition>) {
        fields.refusals.submit(WeaponOps.define, Json.encodeToJsonElement(WeaponSet.serializer(), WeaponSet(weapons)))
    }

    companion object {
        const val NAME = "window.weapons"
        private const val FIRST_WIDTH = 520f
        private const val FIRST_HEIGHT = 480f
    }
}

internal object WeaponDefaults {
    fun weapon(existing: List<WeaponDefinition>): WeaponDefinition {
        val taken = existing.map { it.id }.toSet()
        val id = generateSequence(1) { it + 1 }.map { "weapon_$it" }.first { it !in taken }
        return WeaponDefinition(id, "weapon.$id")
    }
}
