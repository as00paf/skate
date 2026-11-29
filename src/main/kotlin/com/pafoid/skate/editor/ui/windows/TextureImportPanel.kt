package com.pafoid.skate.editor.ui.windows

import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.assets.AssetMeta
import com.pafoid.skate.engine.assets.AssetRegistry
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

/** Writes [value] into [texture]'s sidecar (created with a GUID when missing). False when no project is open. */
fun saveTextureImportSettings(registry: AssetRegistry?, texture: File, value: TextureImportSettings): Boolean {
    if (registry == null) return false
    val meta = AssetMeta.read(texture) ?: run {
        registry.register(texture)
        AssetMeta.read(texture)
    } ?: return false
    AssetMeta.write(texture, value.applyTo(meta))
    return true
}

/**
 * What Apply does: [saveTextureImportSettings], then [reimport] (`AssetsManager.reimportTexture`) so a texture already
 * on screen picks the settings up at once.
 */
fun applyTextureImportSettings(registry: AssetRegistry?, reimport: (File) -> Boolean, texture: File, value: TextureImportSettings): Boolean {
    if (!saveTextureImportSettings(registry, texture, value)) return false
    reimport(texture)
    return true
}

/**
 * The Properties window section for a selected texture file (AST-45, from the EDT-106 audit): sRGB, filtering,
 * mipmaps, wrap and compression, saved in the sidecar with Apply. [save] writes them and reloads the texture where it
 * is loaded, so the viewport shows the change at once; exported games read the packed sidecar.
 */
class TextureImportPanel(
    private val strings: StringManager,
    private val save: (File, TextureImportSettings) -> Boolean,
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
        if (MImGui.checkbox(s("lbl.texture_import.srgb"), v.srgb, "##texture_srgb")) v = v.copy(srgb = !v.srgb)
        MImGui.textDisabled(s("lbl.texture_import.not_applied_yet"))
        v = enumRow("lbl.texture_import.filter", TextureFilter.entries, v.filter) { v.copy(filter = it) } ?: v
        if (MImGui.checkbox(s("lbl.texture_import.mipmaps"), v.mipmaps, "##texture_mipmaps")) v = v.copy(mipmaps = !v.mipmaps)
        v = enumRow("lbl.texture_import.wrap", TextureWrap.entries, v.wrap) { v.copy(wrap = it) } ?: v
        v = enumRow("lbl.texture_import.compression", TextureCompression.entries, v.compression) { v.copy(compression = it) } ?: v
        MImGui.textDisabled(s("lbl.texture_import.not_applied_yet"))
        draft.value = v

        ImGui.spacing()
        ImGui.beginDisabled(!draft.dirty)
        if (strings.tipped(ImGui.button(strings.label("btn.texture_import.revert", "${Icons.UNDO} ")), "btn.texture_import.revert")) draft.revert()
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("btn.texture_import.apply", "${Icons.CHECK} ")), "btn.texture_import.apply")) apply(file)
        ImGui.endDisabled()
    }

    /** Saves the draft; public for the outcome test (the Apply button calls it). */
    fun apply(file: File): Boolean {
        if (!save(file, draft.value)) return false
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
