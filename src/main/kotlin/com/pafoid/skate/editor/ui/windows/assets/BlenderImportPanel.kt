package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.assetimport.blender.BlenderImportSettings
import com.pafoid.skate.editor.assetimport.blender.BlenderImportSettings.ActionMode
import com.pafoid.skate.editor.assetimport.blender.BlenderOutputs
import com.pafoid.skate.editor.assetimport.blender.BlenderSync
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.tools.external.BlenderAvailability
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.type.ImBoolean
import imgui.type.ImInt
import java.io.File

/**
 * The Properties window section for a selected `.blend`: the `blender.*` import settings with Revert and Apply (Apply
 * saves them in the sidecar and re-imports), a Re-import button, the last import and a "Needs Blender" badge when no
 * usable Blender is installed.
 */
class BlenderImportPanel(
    strings: StringManager,
    private val sync: BlenderSync,
) : ImportSettingsPanel<BlenderImportSettings>(
    strings, Icons.CUBE, "btn.blender", BlenderImportSettings(), sync::settingsOf, sync::saveSettings,
) {
    override fun handles(file: File): Boolean = BlenderOutputs.isBlend(file) && !BlenderOutputs.isBlenderSideFile(file)

    override fun underTitle(file: File) {
        if (sync.availability == BlenderAvailability.Missing) {
            MImGui.warningText("${Icons.INFO} ${strings.getString("lbl.blender.needs_blender")}")
            Tooltips.show(strings, "lbl.blender.needs_blender.tooltip")
        }
    }

    override fun rows(file: File, value: BlenderImportSettings): BlenderImportSettings {
        var v = value
        v = boolRow("lbl.blender.apply_modifiers", v.applyModifiers) { v.copy(applyModifiers = it) } ?: v
        v = boolRow("lbl.blender.only_visible", v.onlyVisible) { v.copy(onlyVisible = it) } ?: v
        v = boolRow("lbl.blender.export_actions", v.exportActions) { v.copy(exportActions = it) } ?: v
        val modes = ActionMode.entries.map { strings.getString("lbl.blender.action_mode.${it.name.lowercase()}") }.toTypedArray()
        val mode = ImInt(v.actionMode.ordinal)
        MImGui.propertyRow(strings.getString("lbl.blender.action_mode"), strings.getString("lbl.blender.action_mode.desc")) {
            ImGui.beginDisabled(!v.exportActions)
            if (ImGui.combo("##blender_action_mode", mode, modes, modes.size)) v = v.copy(actionMode = ActionMode.entries[mode.get()])
            ImGui.endDisabled()
        }
        v = boolRow("lbl.blender.auto_reimport", v.autoReimport) { v.copy(autoReimport = it) } ?: v

        ImGui.spacing()
        val record = sync.lastImport(file)
        MImGui.propertyRowReadOnly(
            strings.getString("lbl.blender.last_import"),
            record?.let { strings.getString("lbl.blender.last_import.value", it.importedAt, it.blenderVersion, it.outputs.size.toString()) }
                ?: strings.getString("lbl.blender.never_imported"),
        )
        return v
    }

    override fun afterButtons(file: File) {
        val importing = sync.isImporting(file)
        ImGui.sameLine()
        ImGui.beginDisabled(importing || editing.dirty)
        if (strings.tipped(ImGui.button(strings.label("btn.blender.reimport", "${Icons.ARROW_ROTATE} ")), "btn.blender.reimport")) sync.reimport(file)
        ImGui.endDisabled()
        if (importing) MImGui.textDisabled(strings.getString("lbl.blender.importing"))
    }

    override fun applied(file: File) {
        sync.reimport(file)
    }

    private fun boolRow(key: String, value: Boolean, change: (Boolean) -> BlenderImportSettings): BlenderImportSettings? {
        var result: BlenderImportSettings? = null
        MImGui.propertyRow(strings.getString(key), strings.getString("$key.desc")) {
            val flag = ImBoolean(value)
            if (ImGui.checkbox("##$key", flag)) result = change(flag.get())
        }
        return result
    }
}
