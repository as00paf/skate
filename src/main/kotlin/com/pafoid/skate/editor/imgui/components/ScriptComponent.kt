package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.textBuffer
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.operations.Ref
import com.pafoid.skate.editor.operations.ScriptOps
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import imgui.ImGui
import imgui.type.ImString
import java.io.File

private val pathBuffers = HashMap<ScriptComponent, ImString>()

internal fun ScriptComponent.sourceFile(paths: AssetPaths): File = File(paths.localPath(path))

private fun isScript(path: String): Boolean = File(path).extension.lowercase() in ScriptLanguage.ALL_EXTENSIONS

private fun ScriptComponent.setPath(value: String) =
    EditorViews.run(ScriptOps.setPath, ScriptOps.SetPath(Ref.live(this), value))

fun ScriptComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    ImGui.pushID(System.identityHashCode(this))
    val paths = engine.assetsManager.paths
    val shown = AssetPaths.relativize(path, paths.projectRoot)
    val buffer = pathBuffers.getOrPut(this) { textBuffer(shown) }
    if (!ImGui.isAnyItemActive() && buffer.get() != shown) buffer.set(shown)
    val committed = MImGui.field(strings.getString("lbl.script_editor.path"), "path") {
        ImGui.inputText("##value", buffer)
        ImGui.isItemDeactivatedAfterEdit()
    }
    Tooltips.text(strings.getString("lbl.script_editor.path.tooltip"))
    if (committed) setPath(buffer.get())
    AssetRefPicker.dropTarget(AssetFolder.SCRIPTS, ::isScript, ::setPath)
    val id = "${System.identityHashCode(this)}.path"
    AssetRefPicker.combo(engine, id, path, AssetFolder.SCRIPTS, ::isScript) { setPath(it.orEmpty()) }
    Tooltips.text(strings.getString("inspector.asset_ref.drop_hint", AssetFolder.SCRIPTS.dirName))
    AssetRefPicker.flag(engine, path, AssetFolder.SCRIPTS)
    val file = sourceFile(paths)
    val canEdit = file.isFile
    if (!canEdit) ImGui.beginDisabled()
    val clicked = strings.tippedWith(ImGui.button(strings.getString("btn.script_editor.edit")), if (canEdit) "btn.script_editor.edit.tooltip" else "btn.script_editor.edit.no_file")
    if (!canEdit) ImGui.endDisabled()
    if (clicked && canEdit) {
        EditorViews.scripts.open(file)
    }
    parametersImgui(engine, ScriptParameterCache.of(file), properties)
    ImGui.popID()
}
