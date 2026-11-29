package com.pafoid.skate.editor.ui.windows

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.ExecutionTrackedCommand
import com.pafoid.skate.editor.commands.project.SaveTextureImportSettingsCommand
import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.assets.AssetMeta
import com.pafoid.skate.engine.assets.TextureCompression
import com.pafoid.skate.engine.assets.TextureFilter
import com.pafoid.skate.engine.assets.TextureImportSettings
import com.pafoid.skate.engine.assets.TextureWrap
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.type.ImInt
import java.io.File

/**
 * Edits of one texture's import settings until Apply or Revert (AST-45). Reloads the stored value when another file is
 * shown, or when the sidecar changes on disk while nothing is being edited. Pure.
 */
class TextureSettingsDraft {
    var file: File? = null
        private set
    var saved = TextureImportSettings()
        private set
    var value = TextureImportSettings()

    val dirty: Boolean get() = value != saved

    fun show(file: File, stored: TextureImportSettings) {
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
 * The Properties window section for a selected texture file (AST-45, from the EDT-106 audit): sRGB, filtering,
 * mipmaps, wrap and compression. Apply runs the undoable command [newCommand] makes (a
 * [SaveTextureImportSettingsCommand]) through [execute], which writes the sidecar and reloads the texture where it is
 * loaded, so the viewport shows the change at once; exported games read the packed sidecar.
 */
class TextureImportPanel(
    private val strings: StringManager,
    private val execute: (Command) -> Unit,
    private val newCommand: (File, TextureImportSettings) -> Command,
) : FileInspector {
    private val draft = TextureSettingsDraft()
    private var cachedFor: Pair<File, Long>? = null
    private var cachedSettings = TextureImportSettings()

    override fun handles(file: File): Boolean = TextureImportSettings.isTexture(file)

    override fun render(file: File) {
        draft.show(file, stored(file))
        ImGui.text("${Icons.FILE_IMAGE} ${file.name}")
        ImGui.separator()
        ImGui.spacing()

        var v = draft.value
        if (checkRow("lbl.texture_import.srgb", v.srgb)) v = v.copy(srgb = !v.srgb)
        v = enumRow("lbl.texture_import.filter", TextureFilter.entries, v.filter) { v.copy(filter = it) } ?: v
        if (checkRow("lbl.texture_import.mipmaps", v.mipmaps)) v = v.copy(mipmaps = !v.mipmaps)
        v = enumRow("lbl.texture_import.wrap", TextureWrap.entries, v.wrap) { v.copy(wrap = it) } ?: v
        v = enumRow("lbl.texture_import.compression", TextureCompression.entries, v.compression) { v.copy(compression = it) } ?: v
        // One note naming the two rows that only save for now (REN-56 adds their pixel formats).
        MImGui.textDisabled("${Icons.INFO} ${s("lbl.texture_import.saved_only")}")
        draft.value = v

        ImGui.spacing()
        ImGui.beginDisabled(!draft.dirty)
        if (strings.tipped(ImGui.button(strings.label("btn.texture_import.revert", "${Icons.UNDO} ")), "btn.texture_import.revert")) draft.revert()
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("btn.texture_import.apply", "${Icons.CHECK} ")), "btn.texture_import.apply")) apply(file)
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
    internal val editing: TextureSettingsDraft get() = draft

    /** The sidecar's settings, read again only when the sidecar changes on disk. */
    private fun stored(file: File): TextureImportSettings {
        val key = file to AssetMeta.sidecarOf(file).lastModified()
        if (key != cachedFor) {
            cachedFor = key
            cachedSettings = TextureImportSettings.read(file)
        }
        return cachedSettings
    }

    /** A checkbox row with its help tooltip; true when clicked. */
    private fun checkRow(key: String, value: Boolean): Boolean {
        var clicked = false
        MImGui.propertyRow(s(key), s("$key.desc")) { clicked = ImGui.checkbox("##$key", value) }
        return clicked
    }

    private fun <E : Enum<E>> enumRow(key: String, values: List<E>, current: E, change: (E) -> TextureImportSettings): TextureImportSettings? {
        val labels = EnumLabels.all(strings, values)
        val index = ImInt(current.ordinal)
        var result: TextureImportSettings? = null
        MImGui.propertyRow(s(key), s("$key.desc")) {
            if (ImGui.combo("##$key", index, labels, labels.size)) result = change(values[index.get()])
        }
        return result
    }

    private fun s(key: String) = strings.getString(key)
}
