package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.NumberFields
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.textBuffer
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.Ref
import com.pafoid.skate.editor.operations.ScriptOps
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.scripting.api.ScriptParameter
import com.pafoid.skate.engine.scripting.api.ScriptParameterType
import com.pafoid.skate.engine.scripting.api.ScriptParameters
import imgui.ImGui
import imgui.type.ImString
import java.io.File
import java.util.IdentityHashMap

private val textBuffers = IdentityHashMap<ScriptComponent, HashMap<String, ImString>>()

private val drafts = IdentityHashMap<ScriptComponent, HashMap<String, String>>()

private fun track(drafts: HashMap<String, String>, name: String, raw: String): String? {
    if (ImGui.isItemActive()) drafts[name] = raw else drafts.remove(name)
    return raw.takeIf { ImGui.isItemDeactivatedAfterEdit() }
}

internal object ScriptParameterCache {
    private class Entry(val modified: Long, val length: Long, val parameters: List<ScriptParameter>)

    private val entries = HashMap<String, Entry>()

    fun of(file: File): List<ScriptParameter> = if (file.isFile) read(file) else emptyList()

    private fun read(file: File): List<ScriptParameter> {
        val key = file.absolutePath
        val cached = entries[key]
        if (cached != null && cached.modified == file.lastModified() && cached.length == file.length()) {
            return cached.parameters
        }
        val parameters = runCatching { ScriptParameters.parse(file.readText()) }.getOrDefault(emptyList())
        entries[key] = Entry(file.lastModified(), file.length(), parameters)
        return parameters
    }
}

internal fun ScriptComponent.parametersImgui(
    engine: Engine,
    declared: List<ScriptParameter>,
    values: Map<String, String>,
) {
    val strings = engine.stringManager
    val unused = ScriptParameters.undeclared(declared, values)
    if (declared.isEmpty() && unused.isEmpty()) return
    MImGui.labeledSeparator(strings.getString("lbl.script_params.title"))
    Tooltips.text(strings.getString("lbl.script_params.title.tooltip"))

    ImGui.pushID("params")
    declared.forEach { p ->
        ImGui.pushID(p.name)
        val value = p.normalize(values[p.name])
        val edited = when (p.type) {
            ScriptParameterType.BOOL -> boolField(p, value.toBoolean())
            ScriptParameterType.STRING -> textField(p, value)
            ScriptParameterType.FLOAT, ScriptParameterType.INT -> numberField(p, value)
        }
        if (edited != null) commitProperties(ScriptParameters.withValue(values, p, edited))
        Tooltips.text(strings.getString("lbl.script_params.value.tooltip", p.type.name.lowercase(), p.default))
        ImGui.popID()
    }
    if (unused.isNotEmpty()) unusedValues(strings, unused)
    ImGui.popID()
}

private fun ScriptComponent.commitProperties(values: Map<String, String>) {
    EditorViews.run(ScriptOps.editProperties, ScriptOps.Properties(Ref.live(this), values))
}

private fun boolField(p: ScriptParameter, value: Boolean): String? =
    if (MImGui.checkbox(p.name, value, p.name)) (!value).toString() else null

private fun ScriptComponent.textField(p: ScriptParameter, value: String): String? {
    val held = drafts.getOrPut(this) { HashMap() }
    val text = textBuffers.getOrPut(this) { HashMap() }
        .getOrPut(p.name) { textBuffer(value) }
    if (p.name !in held && text.get() != value) text.set(value)
    return MImGui.field(p.name, p.name) {
        ImGui.inputText("##value", text)
        track(held, p.name, text.get())
    }
}

private fun ScriptComponent.numberField(p: ScriptParameter, value: String): String? {
    val held = drafts.getOrPut(this) { HashMap() }
    val shown = held[p.name] ?: value
    return MImGui.field(p.name, p.name) {
        val raw = if (p.type == ScriptParameterType.FLOAT) {
            val v = floatArrayOf(shown.toFloat())
            NumberFields.dragFloat("##value", v, 0.1f)
            v[0].toString()
        } else {
            val v = intArrayOf(shown.toInt())
            NumberFields.dragInt("##value", v, 1f)
            v[0].toString()
        }
        track(held, p.name, raw)
    }
}

private fun ScriptComponent.unusedValues(strings: StringManager, unused: Collection<String>) {
    MImGui.textDisabled(strings.getString("lbl.script_params.unused"))
    Tooltips.text(strings.getString("lbl.script_params.unused.tooltip"))
    unused.forEach { key ->
        ImGui.pushID("unused:$key")
        val remove = ImGui.smallButton(strings.getString("btn.script_params.remove"))
        if (strings.tipped(remove, "btn.script_params.remove")) {
            commitProperties(LinkedHashMap(properties).apply { remove(key) })
        }
        ImGui.sameLine()
        ImGui.pushTextWrapPos(0f)
        ImGui.textDisabled("$key = ${properties[key]}")
        ImGui.popTextWrapPos()
        ImGui.popID()
    }
}
