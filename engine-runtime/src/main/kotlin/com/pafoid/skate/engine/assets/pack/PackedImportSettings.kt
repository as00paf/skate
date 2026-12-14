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

/** The pack stores a trimmed `.meta` under `<pack path>.meta`; `AssetPaths.localPath` extracts it beside the asset, so settings read as in the editor. */
object PackedImportSettings {
    const val TYPE = "JSON"

    fun sidecarPath(packPath: String): String = "$packPath.${AssetMeta.EXTENSION}"

    /** Keeps only the GUID, importer and import settings (no engine copy hashes). Null when the asset uses the defaults. */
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
