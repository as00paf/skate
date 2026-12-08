package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.events.ScriptEditorAction
import com.pafoid.skate.editor.events.WindowAction
import com.pafoid.skate.editor.ui.handlers.ScriptEditorActionHandler
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.scripting.api.ScriptParameter
import com.pafoid.skate.engine.scripting.api.ScriptParameterType
import com.pafoid.skate.engine.scripting.api.ScriptParameters
import imgui.ImGui
import imgui.type.ImString
import java.io.File
import java.util.IdentityHashMap

private val pathBuffers = HashMap<ScriptComponent, ImString>()

/** Text buffers of String parameters, per component and name, so typing survives frames until the commit. */
private val textBuffers = IdentityHashMap<ScriptComponent, HashMap<String, ImString>>()

/** Values held between frames while a parameter widget is active (typed or dragged); committed on release. */
private val drafts = IdentityHashMap<ScriptComponent, HashMap<String, String>>()

/** Call right after the widget: keeps [raw] as the draft while it is active; returns it once the edit is released. */
private fun track(drafts: HashMap<String, String>, name: String, raw: String): String? {
    if (ImGui.isItemActive()) drafts[name] = raw else drafts.remove(name)
    return raw.takeIf { ImGui.isItemDeactivatedAfterEdit() }
}

/** Declared parameters of a script file, re-read only when the file changes on disk. */
internal object ScriptParameterCache {
    private class Entry(val modified: Long, val length: Long, val parameters: List<ScriptParameter>)

    private val entries = HashMap<String, Entry>()

    fun of(path: String): List<ScriptParameter> {
        val file = File(path)
        if (path.isBlank() || !file.isFile) return emptyList()
        val key = file.absolutePath
        val cached = entries[key]
        if (cached != null && cached.modified == file.lastModified() && cached.length == file.length()) return cached.parameters
        val parameters = runCatching { ScriptParameters.parse(file.readText()) }.getOrDefault(emptyList())
        entries[key] = Entry(file.lastModified(), file.length(), parameters)
        return parameters
    }
}

fun ScriptComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    ImGui.pushID(System.identityHashCode(this))
    val buffer = pathBuffers.getOrPut(this) { ImString(path, 512) }
    if (!ImGui.isAnyItemActive() && buffer.get() != path) buffer.set(path)
    // EDT-123: one undoable change when the edit ends (Enter or focus leaves), not a direct write per keystroke
    val committed = MImGui.field(strings.getString("lbl.script_editor.path"), "path") {
        ImGui.inputText("##value", buffer)
        ImGui.isItemDeactivatedAfterEdit()
    }
    Tooltips.always(strings.getString("lbl.script_editor.path.tooltip"))
    if (committed) engine.eventSystem.publish(ScriptEditorAction.SetPath(this, buffer.get()))
    val file = File(path)
    val canEdit = file.isFile
    if (!canEdit) ImGui.beginDisabled()
    val clicked = strings.tippedWith(ImGui.button(strings.getString("btn.script_editor.edit")), if (canEdit) "btn.script_editor.edit.tooltip" else "btn.script_editor.edit.no_file")
    if (!canEdit) ImGui.endDisabled()
    if (clicked && canEdit) {
        engine.eventSystem.publish(ScriptEditorAction.Open(file))
        engine.eventSystem.publish(WindowAction.Show(ScriptEditorActionHandler.WINDOW))
    }
    parametersImgui(engine)
    ImGui.popID()
}

/** SCR-08: one widget per parameter the script declares; every change is one undoable command. */
private fun ScriptComponent.parametersImgui(engine: Engine) {
    val strings = engine.stringManager
    val declared = ScriptParameterCache.of(path)
    val unused = ScriptParameters.undeclared(declared, properties)
    if (declared.isEmpty() && unused.isEmpty()) return
    MImGui.labeledSeparator(strings.getString("lbl.script_params.title"))
    Tooltips.always(strings.getString("lbl.script_params.title.tooltip"))
    fun commit(values: Map<String, String>) = engine.eventSystem.publish(ScriptEditorAction.EditProperties(this, values))

    ImGui.pushID("params")
    declared.forEach { p ->
        ImGui.pushID(p.name)
        val value = p.normalize(properties[p.name])
        when (p.type) {
            ScriptParameterType.BOOL -> {
                if (MImGui.checkbox(p.name, value.toBoolean(), p.name)) {
                    commit(ScriptParameters.withValue(properties, p, (!value.toBoolean()).toString()))
                }
            }
            ScriptParameterType.STRING -> {
                val held = drafts.getOrPut(this) { HashMap() }
                // Resizable (EDT-123): a long value is not cut at the buffer's first size
                val text = textBuffers.getOrPut(this) { HashMap() }.getOrPut(p.name) { ImString(value, 256).apply { inputData.isResizable = true } }
                if (p.name !in held && text.get() != value) text.set(value)
                val edited = MImGui.field(p.name, p.name) {
                    ImGui.inputText("##value", text)
                    track(held, p.name, text.get())
                }
                if (edited != null) commit(ScriptParameters.withValue(properties, p, edited))
            }
            ScriptParameterType.FLOAT, ScriptParameterType.INT -> {
                val held = drafts.getOrPut(this) { HashMap() }
                val shown = held[p.name] ?: value
                val released = MImGui.field(p.name, p.name) {
                    val raw = if (p.type == ScriptParameterType.FLOAT) {
                        val v = floatArrayOf(shown.toFloat())
                        ImGui.dragFloat("##value", v, 0.1f)
                        v[0].toString()
                    } else {
                        val v = intArrayOf(shown.toInt())
                        ImGui.dragInt("##value", v, 1f)
                        v[0].toString()
                    }
                    track(held, p.name, raw)
                }
                if (released != null) commit(ScriptParameters.withValue(properties, p, released))
            }
        }
        Tooltips.always(strings.getString("lbl.script_params.value.tooltip", p.type.name.lowercase(), p.default))
        ImGui.popID()
    }

    if (unused.isNotEmpty()) {
        MImGui.textDisabled(strings.getString("lbl.script_params.unused"))
        Tooltips.always(strings.getString("lbl.script_params.unused.tooltip"))
        unused.forEach { key ->
            ImGui.pushID("unused:$key")
            // EDT-123: the button first, so a long value cannot push it out of a narrow dock; the value wraps
            if (strings.tipped(ImGui.smallButton(strings.getString("btn.script_params.remove")), "btn.script_params.remove")) {
                commit(LinkedHashMap(properties).apply { remove(key) })
            }
            ImGui.sameLine()
            ImGui.pushTextWrapPos(0f)
            ImGui.textDisabled("$key = ${properties[key]}")
            ImGui.popTextWrapPos()
            ImGui.popID()
        }
    }
    ImGui.popID()
}
