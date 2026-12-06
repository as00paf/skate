package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.ExecutionTrackedCommand
import com.pafoid.skate.editor.commands.project.SaveModelImportSettingsCommand
import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.meta.ModelCollision
import com.pafoid.skate.engine.assets.meta.ModelUpAxis
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.type.ImFloat
import imgui.type.ImInt
import java.io.File

/**
 * Edits of one model's import settings until Apply or Revert (AST-46). Reloads the stored value when another file is
 * shown, or when the sidecar changes on disk while nothing is being edited. Pure.
 */
class ModelSettingsDraft {
    var file: File? = null
        private set
    var saved = ModelImportSettings()
        private set
    var value = ModelImportSettings()

    val dirty: Boolean get() = value != saved

    fun show(file: File, stored: ModelImportSettings) {
        if (file != this.file || !dirty) {
            this.file = file
            saved = stored
            value = stored
        }
    }

    fun revert() {
        value = saved
    }

    fun applied() {
        saved = value
    }
}

/**
 * The Properties window section for a selected model file (AST-46, from the EDT-106 audit): scale, up axis,
 * collision and material extraction. Apply runs the undoable command [newCommand] makes (a
 * [SaveModelImportSettingsCommand]) through [execute], which writes the sidecar and reloads the model where it is
 * loaded, so the viewport shows the change at once; exported games read the packed sidecar.
 */
class ModelImportPanel(
    private val strings: StringManager,
    private val execute: (Command) -> Unit,
    private val newCommand: (File, ModelImportSettings) -> Command,
) : FileInspector {
    private val draft = ModelSettingsDraft()
    private var cachedFor: Pair<File, Long>? = null
    private var cachedSettings = ModelImportSettings()

    override fun handles(file: File): Boolean = ModelImportSettings.isModel(file)

    override fun render(file: File) {
        draft.show(file, stored(file))
        ImGui.text("${Icons.CUBE} ${file.name}")
        ImGui.separator()
        ImGui.spacing()

        var v = draft.value
        v = scaleRow(v)
        v = enumRow("lbl.model_import.up_axis", ModelUpAxis.entries, v.upAxis) { v.copy(upAxis = it) } ?: v
        v = enumRow("lbl.model_import.collision", ModelCollision.entries, v.collision) { v.copy(collision = it) } ?: v
        if (checkRow("lbl.model_import.extract_materials", v.extractMaterials)) v = v.copy(extractMaterials = !v.extractMaterials)
        MImGui.textDisabled("${Icons.INFO} ${s("lbl.model_import.saved_only")}")
        draft.value = v

        ImGui.spacing()
        ImGui.beginDisabled(!draft.dirty)
        if (strings.tipped(ImGui.button(strings.label("btn.model_import.revert", "${Icons.UNDO} ")), "btn.model_import.revert")) draft.revert()
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("btn.model_import.apply", "${Icons.CHECK} ")), "btn.model_import.apply")) apply(file)
        ImGui.endDisabled()
    }

    /** Runs the save command for the draft; public for the outcome test (the Apply button calls it). */
    fun apply(file: File): Boolean {
        val command = newCommand(file, draft.value)
        execute(command)
        if ((command as? ExecutionTrackedCommand)?.wasSuccessful() == false) return false
        draft.applied()
        cachedFor = null
        return true
    }

    /** The draft being edited, for tests. */
    internal val editing: ModelSettingsDraft get() = draft

    /** The sidecar's settings, read again only when the sidecar changes on disk. */
    private fun stored(file: File): ModelImportSettings {
        val key = file to AssetMeta.sidecarOf(file).lastModified()
        if (key != cachedFor) {
            cachedFor = key
            cachedSettings = ModelImportSettings.read(file)
        }
        return cachedSettings
    }

    /** The scale field: a positive number; anything else keeps the previous value. */
    private fun scaleRow(v: ModelImportSettings): ModelImportSettings {
        val input = ImFloat(v.scale)
        var result = v
        MImGui.propertyRow(s("lbl.model_import.scale"), s("lbl.model_import.scale.desc")) {
            if (ImGui.inputFloat("##lbl.model_import.scale", input, 0f, 0f, "%.4f") && input.get() > 0f) result = v.copy(scale = input.get())
        }
        return result
    }

    /** A checkbox row with its help tooltip; true when clicked. */
    private fun checkRow(key: String, value: Boolean): Boolean {
        var clicked = false
        MImGui.propertyRow(s(key), s("$key.desc")) { clicked = ImGui.checkbox("##$key", value) }
        return clicked
    }

    private fun <E : Enum<E>> enumRow(key: String, values: List<E>, current: E, change: (E) -> ModelImportSettings): ModelImportSettings? {
        val labels = EnumLabels.all(strings, values)
        val index = ImInt(current.ordinal)
        var result: ModelImportSettings? = null
        MImGui.propertyRow(s(key), s("$key.desc")) {
            if (ImGui.combo("##$key", index, labels, labels.size)) result = change(values[index.get()])
        }
        return result
    }

    private fun s(key: String) = strings.getString(key)
}
