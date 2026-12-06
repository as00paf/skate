package com.pafoid.skate.engine.assets.pack

import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.audio.SoundImportSettings
import com.pafoid.skate.engine.audio.isSoundFile
import com.pafoid.skate.engine.audio.soundImportSettingsOf
import com.pafoid.skate.engine.ui.FontImportSettings
import com.pafoid.skate.engine.ui.fontImportSettingsFrom
import com.pafoid.skate.engine.ui.isFontFile
import java.io.File

/**
 * Import settings in an exported game: a sound's (AST-52: stream mode, default bus, loop points) and a texture's
 * (AST-45: filtering, mipmaps, wrap, sRGB, compression) a model's (AST-46: scale, up axis, collision, materials) and a font's (GUI-22: size, spread, atlas width, charset). The pack stores a trimmed copy of the asset's `.meta` sidecar
 * under `<pack path>.meta`; [com.pafoid.skate.engine.assets.project.AssetPaths.localPath] extracts it next to the asset, so
 * the settings are read from it exactly as in the editor.
 */
object PackedImportSettings {
    const val TYPE = "JSON"

    /** Pack path of the sidecar of the asset packed at [packPath]. */
    fun sidecarPath(packPath: String): String = "$packPath.${AssetMeta.EXTENSION}"

    /**
     * The packed sidecar of [asset] (packed at [packPath]): its GUID, importer and import settings only (other keys,
     * such as engine copy hashes, stay out of the game). Null when [asset] has no import settings or uses the defaults.
     */
    fun input(asset: File, packPath: String): PackInput? {
        val meta = AssetMeta.read(asset) ?: return null
        val settings = importSettings(asset, meta.settings) ?: return null
        val packed = meta.copy(schema = AssetMeta.CURRENT_SCHEMA, settings = settings)
        return PackInput(AssetMeta.sidecarOf(asset).absolutePath, sidecarPath(packPath), TYPE, AssetMeta.encode(packed).toByteArray(Charsets.UTF_8))
    }

    private fun importSettings(asset: File, stored: Map<String, String>): Map<String, String>? = when {
        isSoundFile(asset) ->
            soundImportSettingsOf(stored).takeIf { it != SoundImportSettings() }?.toSettings()
        TextureImportSettings.isTexture(asset) ->
            TextureImportSettings.from(stored).takeIf { it != TextureImportSettings() }?.toSettings()
        ModelImportSettings.isModel(asset) ->
            ModelImportSettings.from(stored).takeIf { it != ModelImportSettings() }?.toSettings()
        isFontFile(asset) ->
            fontImportSettingsFrom(stored).takeIf { it != FontImportSettings() }?.toSettings()
        else -> null
    }
}
