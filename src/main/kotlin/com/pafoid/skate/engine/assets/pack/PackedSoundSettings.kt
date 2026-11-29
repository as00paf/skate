package com.pafoid.skate.engine.assets.pack

import com.pafoid.skate.engine.assets.AssetMeta
import com.pafoid.skate.engine.audio.SoundImportSettings
import java.io.File

/**
 * A sound's import settings (AUD-14: stream mode, default bus, loop points) in an exported game (AST-52). The pack
 * stores a trimmed copy of the sound's `.meta` sidecar under `<pack path>.meta`; [com.pafoid.skate.engine.assets.AssetPaths.localPath]
 * extracts it next to the sound, so [SoundImportSettings.read] finds it exactly as in the editor.
 */
object PackedSoundSettings {
    const val TYPE = "JSON"

    /** Pack path of the sidecar of the asset packed at [packPath]. */
    fun sidecarPath(packPath: String): String = "$packPath.${AssetMeta.EXTENSION}"

    /**
     * The packed sidecar of [sound] (packed at [packPath]): its GUID, importer and `sound.*` settings only (other keys,
     * such as engine copy hashes, stay out of the game). Null when [sound] is not a sound or uses only the defaults.
     */
    fun input(sound: File, packPath: String): PackInput? {
        if (!SoundImportSettings.isSound(sound)) return null
        val meta = AssetMeta.read(sound) ?: return null
        val settings = SoundImportSettings.from(meta.settings)
        if (settings == SoundImportSettings()) return null
        val packed = meta.copy(schema = AssetMeta.CURRENT_SCHEMA, settings = settings.toSettings())
        return PackInput(AssetMeta.sidecarOf(sound).absolutePath, sidecarPath(packPath), TYPE, AssetMeta.encode(packed).toByteArray(Charsets.UTF_8))
    }
}
