package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.NumberFields
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.assets.meta.ModelCollision
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import com.pafoid.skate.engine.assets.meta.ModelUpAxis
import com.pafoid.skate.engine.core.StringManager
import imgui.type.ImFloat
import java.io.File

class ModelImportPanel(
    strings: StringManager,
    save: (File, ModelImportSettings) -> Boolean,
) : ImportSettingsPanel<ModelImportSettings>(strings, Icons.CUBE, "btn.model_import", ModelImportSettings(), { ModelImportSettings.read(it) }, save) {
    override fun handles(file: File): Boolean = ModelImportSettings.isModel(file)

    override fun rows(file: File, value: ModelImportSettings): ModelImportSettings {
        var v = scaleRow(value)
        v = enumRow("lbl.model_import.up_axis", ModelUpAxis.entries, v.upAxis) { v.copy(upAxis = it) } ?: v
        v = enumRow("lbl.model_import.collision", ModelCollision.entries, v.collision) { v.copy(collision = it) } ?: v
        if (checkRow("lbl.model_import.extract_materials", v.extractMaterials)) v = v.copy(extractMaterials = !v.extractMaterials)
        MImGui.textDisabled("${Icons.INFO} ${s("lbl.model_import.saved_only")}")
        return v
    }

    private fun scaleRow(v: ModelImportSettings): ModelImportSettings {
        val input = ImFloat(v.scale)
        var result = v
        MImGui.propertyRow(s("lbl.model_import.scale"), s("lbl.model_import.scale.desc")) {
            if (NumberFields.inputFloat("##lbl.model_import.scale", input, "%.4f") && input.get() > 0f) {
                result = v.copy(scale = input.get())
            }
        }
        return result
    }
}
