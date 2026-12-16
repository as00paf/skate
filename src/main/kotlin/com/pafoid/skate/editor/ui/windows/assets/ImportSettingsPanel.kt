package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.type.ImInt
import java.io.File

/** An import panel's edit of one file's settings: [value] is edited, [saved] is what the sidecar holds. */
class ImportSettingsDraft<T>(initial: T) {
    var file: File? = null
        private set
    var saved: T = initial
        private set
    var value: T = initial

    val dirty: Boolean get() = value != saved

    /** Shows [stored] for [file], unless [file] is already shown with unsaved edits. */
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

/**
 * The frame every import settings section of the Properties window shares: the file's [icon] and name, the settings
 * [read] from its sidecar (read again only when the sidecar changes on disk), the panel's [rows], then Revert and Apply
 * (`<buttonKeys>.revert` and `.apply`). Apply [save]s the [sanitize]d value.
 */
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

    /** Draws the settings rows of [file] for [value] and returns the edited value. */
    protected abstract fun rows(file: File, value: T): T

    /** Drawn under the file name (a warning badge). */
    protected open fun underTitle(file: File) {}

    /** Drawn after Revert and Apply, on their line when it starts with `sameLine`. */
    protected open fun afterButtons(file: File) {}

    /** Runs after a successful Apply. */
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

    /** A checkbox row named by [key] (and `<key>.desc`); true when it was clicked. */
    protected fun checkRow(key: String, value: Boolean): Boolean {
        var clicked = false
        MImGui.propertyRow(s(key), s("$key.desc")) { clicked = ImGui.checkbox("##$key", value) }
        return clicked
    }

    /** A combo row of [values]; the [change]d settings when another value was picked, else null. */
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

/** Rows shared by the file inspectors and import panels. */
internal object FileInspectorRows {
    /** The file's [icon] and name, the [hint] under it, a separator and a little space. */
    fun header(icon: String, file: File, hint: String) {
        ImGui.text("$icon ${file.name}")
        MImGui.textDisabled(hint)
        ImGui.separator()
        ImGui.spacing()
    }

    /**
     * Revert and Apply (`<keys>.revert`, `<keys>.apply`), both disabled while nothing is [dirty]; Apply also while
     * [canApply] is false (the draft has problems).
     */
    fun revertApply(strings: StringManager, keys: String, dirty: Boolean, canApply: Boolean = true, revert: () -> Unit, apply: () -> Unit) {
        ImGui.beginDisabled(!dirty)
        if (strings.tipped(ImGui.button(strings.label("$keys.revert", "${Icons.UNDO} ")), "$keys.revert")) revert()
        ImGui.sameLine()
        ImGui.beginDisabled(!canApply)
        if (strings.tipped(ImGui.button(strings.label("$keys.apply", "${Icons.CHECK} ")), "$keys.apply")) apply()
        ImGui.endDisabled()
        ImGui.endDisabled()
    }
}

/**
 * When a file inspector last read its file: it reads again when another file is shown or the file changed on disk,
 * and an Apply marks the written version as read.
 */
internal class LoadedFile {
    private var key: Pair<File, Long>? = null

    /** Hands [file]'s text to [show] unless that version was read last and [shown] is [file]. */
    fun refresh(file: File, shown: File?, show: (String) -> Unit) {
        val now = file to file.lastModified()
        if (now == key && file == shown) return
        key = now
        runCatching { file.readText() }.getOrNull()?.let(show)
    }

    /** After an Apply wrote [file]. */
    fun saved(file: File) {
        key = file to file.lastModified()
    }

    /** True when [file] is the one read and it changed on disk since. */
    fun changedOnDisk(file: File): Boolean = key?.let { it.first == file && it.second != file.lastModified() } == true
}
