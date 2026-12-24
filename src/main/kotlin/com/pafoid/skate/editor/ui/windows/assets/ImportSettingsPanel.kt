package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.SaveKey
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.type.ImInt
import java.io.File

class ImportSettingsDraft<T>(initial: T) {
    var file: File? = null
        private set
    var saved: T = initial
        private set
    var value: T = initial

    val dirty: Boolean get() = value != saved

    fun show(file: File, stored: T) {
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

abstract class ImportSettingsPanel<T>(
    protected val strings: StringManager,
    private val icon: String,
    private val buttonKeys: String,
    initial: T,
    private val read: (File) -> T,
    private val save: (File, T) -> Boolean,
    private val sanitize: (T) -> T = { it },
) : FileInspector {
    private val draft = ImportSettingsDraft(initial)
    private var cachedFor: Pair<File, Long>? = null
    private var cachedSettings = initial

    internal val editing: ImportSettingsDraft<T> get() = draft

    protected abstract fun rows(file: File, value: T): T

    protected open fun underTitle(file: File) {}

    protected open fun afterButtons(file: File) {}

    protected open fun applied(file: File) {}

    override fun render(file: File) {
        draft.show(file, stored(file))
        ImGui.text("$icon ${file.name}")
        underTitle(file)
        ImGui.separator()
        ImGui.spacing()
        draft.value = rows(file, draft.value)
        ImGui.spacing()
        FileInspectorRows.revertApply(strings, buttonKeys, draft.dirty, revert = draft::revert) { apply(file) }
        afterButtons(file)
    }

    fun apply(file: File): Boolean {
        val value = sanitize(draft.value)
        if (!save(file, value)) return false
        draft.value = value
        draft.applied()
        cachedFor = null
        applied(file)
        return true
    }

    private fun stored(file: File): T {
        val key = file to AssetMeta.sidecarOf(file).lastModified()
        if (key != cachedFor) {
            cachedFor = key
            cachedSettings = read(file)
        }
        return cachedSettings
    }

    protected fun checkRow(key: String, value: Boolean): Boolean {
        var clicked = false
        MImGui.propertyRow(s(key), s("$key.desc")) { clicked = ImGui.checkbox("##$key", value) }
        return clicked
    }

    protected fun <E : Enum<E>> enumRow(key: String, values: List<E>, current: E, change: (E) -> T): T? {
        val labels = EnumLabels.all(strings, values)
        val index = ImInt(current.ordinal)
        var result: T? = null
        MImGui.propertyRow(s(key), s("$key.desc")) {
            if (ImGui.combo("##$key", index, labels, labels.size)) result = change(values[index.get()])
        }
        return result
    }

    protected fun s(key: String): String = strings.getString(key)
}

internal object FileInspectorRows {
    fun header(icon: String, file: File, hint: String) {
        ImGui.text("$icon ${file.name}")
        MImGui.textDisabled(hint)
        ImGui.separator()
        ImGui.spacing()
    }

    fun revertApply(strings: StringManager, keys: String, dirty: Boolean, canApply: Boolean = true, revert: () -> Unit, apply: () -> Unit) {
        ImGui.beginDisabled(!dirty)
        if (strings.tipped(ImGui.button(strings.label("$keys.revert", "${Icons.UNDO} ")), "$keys.revert")) revert()
        ImGui.sameLine()
        ImGui.beginDisabled(!canApply)
        if (strings.tipped(ImGui.button(strings.label("$keys.apply", "${Icons.CHECK} ")), "$keys.apply")) apply()
        if (dirty && SaveKey.pressedInWindow() && canApply) apply()
        ImGui.endDisabled()
        ImGui.endDisabled()
    }
}

internal class LoadedFile {
    private var key: Pair<File, Long>? = null

    fun refresh(file: File, shown: File?, show: (String) -> Unit) {
        val now = file to file.lastModified()
        if (now == key && file == shown) return
        key = now
        runCatching { file.readText() }.getOrNull()?.let(show)
    }

    fun saved(file: File) {
        key = file to file.lastModified()
    }

    fun changedOnDisk(file: File): Boolean = key?.let { it.first == file && it.second != file.lastModified() } == true
}
