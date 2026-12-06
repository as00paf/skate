package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.core.Engine
import imgui.ImGui

/**
 * A texture field as an asset reference (REN-50): label with its tooltip, the current file, the Textures picker
 * ([AssetRefPicker]: project files and engine defaults, with a filter) and a drop target for textures dragged from the
 * Asset Browser. [load] turns the picked path into a texture; [onPick] gets it, or null for None, and should publish an
 * undoable command. Nothing is reported when the same file is picked again.
 */
internal fun textureRefRow(
    engine: Engine,
    id: String,
    labelKey: String,
    current: Texture?,
    load: (String) -> Texture?,
    onPick: (Texture?) -> Unit,
) {
    val strings = engine.stringManager
    val kind = AssetFolder.TEXTURES
    val path = current?.filePath?.takeIf { it.isNotEmpty() }
    fun pick(picked: String?) {
        if (picked == path) return
        if (picked == null) onPick(null) else load(picked)?.let(onPick)
    }
    ImGui.pushID(id)
    ImGui.pushTextWrapPos(0f)
    ImGui.textUnformatted(strings.getString(labelKey))
    Tooltips.showIfPresent(strings, labelKey + Tooltips.SUFFIX)
    ImGui.textDisabled(path ?: strings.getString("inspector.asset_ref.none"))
    ImGui.popTextWrapPos()
    AssetRefPicker.dropTarget(kind, ::pick)
    AssetRefPicker.combo(engine, id, path, kind, ::pick)
    AssetRefPicker.dropTarget(kind, ::pick)
    AssetRefPicker.flag(engine, path, kind)
    ImGui.popID()
}
