package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.project.SaveConfigFileCommand
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.gameplay.combat.DamageTypeDef
import com.pafoid.skate.engine.gameplay.combat.DamageTypeSet
import com.pafoid.skate.engine.gameplay.combat.DamageTypes
import imgui.ImGui
import imgui.type.ImString
import java.io.File

private const val DAMAGE = "damage.file"

/**
 * Edits of one `*.damage.json` until Apply or Revert (GPL-45). Reloads when another file is shown, or when the file
 * changes on disk while nothing is being edited. Pure.
 */
class DamageTypeFileDraft {
    var file: File? = null
        private set
    private var saved: DamageTypeSet? = null

    var set: DamageTypeSet = DamageTypeSet()
        private set

    /** The file is not a readable damage-type set: nothing to edit. */
    var error: String? = null
        private set

    val dirty: Boolean get() = saved != null && set != saved

    fun show(file: File, text: String) {
        if (file == this.file && dirty) return
        this.file = file
        val parsed = runCatching { DamageTypeSet.fromJson(text) }
        error = parsed.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }
        saved = parsed.getOrNull()
        revert()
    }

    fun edit(next: DamageTypeSet) {
        set = next
    }

    fun revert() {
        set = saved ?: DamageTypeSet()
    }

    fun applied() {
        saved = set
    }

    /** String keys of what stops the set from being saved, one per problem kind. */
    fun problems(): List<String> = set.problems().map { (problem, _) -> "$DAMAGE.problem.${problem.name.lowercase()}" }.distinct()

    fun text(): String = set.toJson()
}

/**
 * The Properties window section for a `*.damage.json` (GPL-45): the engine's built-in types (read-only), then the
 * file's types, each with its id, display name key and note, added and removed here; Revert and Apply (an undoable
 * [SaveConfigFileCommand]). The types are offered wherever the editor picks a damage type (item resistances).
 */
class DamageTypeFileInspector(
    private val strings: StringManager,
    /** Runs the save as an undoable command; the editor's undo manager reports a failure in the error dialog. */
    private val execute: (Command) -> Unit = { it.execute() },
) : FileInspector {
    internal val draft = DamageTypeFileDraft()
    private var loadedFor: Pair<File, Long>? = null

    override fun handles(file: File): Boolean = DamageTypeSet.handles(file)

    internal fun refresh(file: File) {
        val key = file to file.lastModified()
        if (key == loadedFor && file == draft.file) return
        loadedFor = key
        runCatching { file.readText() }.getOrNull()?.let { draft.show(file, it) }
    }

    /** Saves the draft to [file]; false when it has problems or the write failed. */
    internal fun apply(file: File): Boolean {
        if (draft.problems().isNotEmpty()) return false
        val command = SaveConfigFileCommand(file, draft.text())
        execute(command)
        if (!command.wasSuccessful()) return false
        draft.applied()
        loadedFor = file to file.lastModified()
        return true
    }

    override fun render(file: File) {
        refresh(file)
        ImGui.text("${Icons.SLIDERS} ${file.name}")
        MImGui.textDisabled(strings.getString("$DAMAGE.hint"))
        ImGui.separator()
        ImGui.spacing()
        draft.error?.let {
            MImGui.warningText("${Icons.INFO} ${strings.getString("$DAMAGE.invalid", it)}")
            return
        }
        MImGui.textDisabled(strings.getString("$DAMAGE.built_in", DamageTypes.BUILT_IN.joinToString(", ") { it.id }))
        Tooltips.showIfPresent(strings, "$DAMAGE.built_in${Tooltips.SUFFIX}")
        ImGui.spacing()

        val set = draft.set
        var edit: ((DamageTypeSet) -> DamageTypeSet)? = null
        set.types.forEachIndexed { i, type ->
            ImGui.pushID("damage.type.$i")
            ImGui.textUnformatted(type.id.ifBlank { "#$i" })
            ImGui.sameLine()
            if (strings.tipped(ImGui.smallButton("-##remove"), "inspector.list.remove")) edit = { it.removed(i) }
            field("id", type.id) { v -> edit = { it.replaced(i, type.copy(id = v)) } }
            field("nameKey", type.nameKey) { v -> edit = { it.replaced(i, type.copy(nameKey = v)) } }
            field("description", type.description) { v -> edit = { it.replaced(i, type.copy(description = v)) } }
            ImGui.separator()
            ImGui.popID()
        }
        if (strings.tipped(ImGui.button(strings.label("$DAMAGE.add", "+ ")), "$DAMAGE.add")) edit = DamageTypeSet::added
        edit?.let { draft.edit(it(draft.set)) }

        draft.problems().forEach { MImGui.warningText("${Icons.INFO} ${strings.getString(it)}") }
        ImGui.spacing()
        ImGui.beginDisabled(!draft.dirty)
        if (strings.tipped(ImGui.button(strings.label("btn.config.revert", "${Icons.UNDO} ")), "btn.config.revert")) draft.revert()
        ImGui.sameLine()
        ImGui.beginDisabled(draft.problems().isNotEmpty())
        if (strings.tipped(ImGui.button(strings.label("btn.config.apply", "${Icons.CHECK} ")), "btn.config.apply")) apply(file)
        ImGui.endDisabled()
        ImGui.endDisabled()
    }

    private fun field(name: String, value: String, set: (String) -> Unit) {
        val key = "$DAMAGE.$name"
        MImGui.row(strings.getString(key), "damage.$name", labelExtra = { Tooltips.showIfPresent(strings, key + Tooltips.SUFFIX) }) {
            val buffer = ImString(value, 256)
            ImGui.setNextItemWidth(-1f)
            if (ImGui.inputText("##$name", buffer)) set(buffer.get())
            Tooltips.showIfPresent(strings, key + Tooltips.SUFFIX)
        }
    }
}

/** A starter damage-type set for New Damage Types (GPL-45): one type to rename. */
internal fun starterDamageTypes(): DamageTypeSet = DamageTypeSet(listOf(DamageTypeDef("fire", "damage.fire")))
