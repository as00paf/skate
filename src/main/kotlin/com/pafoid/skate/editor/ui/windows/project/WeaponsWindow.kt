package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.WeaponOps
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import imgui.ImGui
import imgui.flag.ImGuiCond
import imgui.type.ImString
import kotlinx.serialization.json.Json

class WeaponsWindow(
    private val engine: Engine,
    private val hasProject: () -> Boolean = { true },
    private val library: () -> WeaponLibrary,
) : EditorWindow(NAME) {
    private val strings = engine.stringManager
    private val fields = WeaponFields(strings)

    override val icon: String = Icons.STAR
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
        for (section in WeaponRows.sections) {
            val rows = section.rowsFor(w)
            if (rows.isEmpty()) continue
            section.titleKey?.let { ImGui.separatorText(strings.getString(it)) }
            for (row in rows) {
                row.draw(fields, w, ::update)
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
        EditorViews.run(WeaponOps.define, Json.encodeToJsonElement(WeaponSet.serializer(), WeaponSet(weapons)))
    }

    companion object {
        const val NAME = "window.weapons"
        private const val FIRST_WIDTH = 520f
        private const val FIRST_HEIGHT = 480f
    }
}

/** The labelled, tooltipped inputs of one weapon; a field is committed when its input loses focus. */
class WeaponFields(private val strings: StringManager) {
    private val texts = HashMap<String, ImString>()

    private fun tip(field: String) = Tooltips.showIfPresent(strings, "weapons.field.$field.tooltip")

    private fun probe(field: String, value: String) {
        val key = "weapons.field.$field"
        if (UiProbe.active) UiProbe.item(key, strings.getString(key), value = value)
    }

    fun toggle(field: String, value: Boolean, commit: (Boolean) -> Unit) {
        val clicked = ImGui.checkbox(strings.label("weapons.field.$field"), value)
        probe(field, if (value) "on" else "off")
        tip(field)
        if (clicked) commit(!value)
    }

    fun decimal(field: String, value: Float, commit: (Float) -> Unit) =
        text(field, value.toString()) { raw -> raw.toFloatOrNull()?.takeIf { it.isFinite() }?.let(commit) }

    fun whole(field: String, value: Int, commit: (Int) -> Unit) =
        text(field, value.toString()) { raw -> raw.toIntOrNull()?.let(commit) }

    fun text(field: String, shown: String, commit: (String) -> Unit) {
        val buffer = texts.getOrPut(bufferKey(field)) { ImString(shown, TEXT_LIMIT) }
        ImGui.inputText(strings.label("weapons.field.$field"), buffer)
        probe(field, buffer.get())
        tip(field)
        if (ImGui.isItemDeactivatedAfterEdit()) {
            commit(buffer.get().trim())
        } else if (!ImGui.isItemActive()) {
            buffer.set(shown)
        }
    }

    fun <T : Enum<T>> choice(field: String, value: T, options: List<T>, commit: (T) -> Unit) {
        val key = "weapons.field.$field"
        MImGui.combo(key, strings.label(key), strings.getString("weapons.$field.${value.name}")) {
            for (option in options) {
                val entry = "${strings.getString("weapons.$field.${option.name}")}###weapons.$field.${option.name}"
                if (MImGui.comboItem(entry, option == value)) commit(option)
            }
        }
        tip(field)
    }

    private fun bufferKey(field: String) = ImGui.getID(field).toString()

    private companion object {
        const val TEXT_LIMIT = 256
    }
}

internal object WeaponDefaults {
    fun weapon(existing: List<WeaponDefinition>): WeaponDefinition {
        val taken = existing.map { it.id }.toSet()
        val id = generateSequence(1) { it + 1 }.map { "weapon_$it" }.first { it !in taken }
        return WeaponDefinition(id, "weapon.$id")
    }
}
