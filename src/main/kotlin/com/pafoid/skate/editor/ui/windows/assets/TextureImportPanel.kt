package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.assets.meta.TextureCompression
import com.pafoid.skate.engine.assets.meta.TextureFilter
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.assets.meta.TextureWrap
import com.pafoid.skate.engine.core.StringManager
import java.io.File

class TextureImportPanel(
    strings: StringManager,
    /** Writes the settings (the editor runs the import settings operation); true when they were saved. */
    save: (File, TextureImportSettings) -> Boolean,
) : ImportSettingsPanel<TextureImportSettings>(
    strings, Icons.FILE_IMAGE, "btn.texture_import", TextureImportSettings(), { TextureImportSettings.read(it) }, save,
) {
    override fun handles(file: File): Boolean = TextureImportSettings.isTexture(file)

    override fun rows(file: File, value: TextureImportSettings): TextureImportSettings {
        var v = value
        if (checkRow("lbl.texture_import.srgb", v.srgb)) v = v.copy(srgb = !v.srgb)
        v = enumRow("lbl.texture_import.filter", TextureFilter.entries, v.filter) { v.copy(filter = it) } ?: v
        if (checkRow("lbl.texture_import.mipmaps", v.mipmaps)) v = v.copy(mipmaps = !v.mipmaps)
        v = enumRow("lbl.texture_import.wrap", TextureWrap.entries, v.wrap) { v.copy(wrap = it) } ?: v
        v = enumRow("lbl.texture_import.compression", TextureCompression.entries, v.compression) { v.copy(compression = it) } ?: v
        return v
    }
}
