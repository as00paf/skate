package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.audio.SoundImportSettings
import java.io.File

/**
 * Applies the sound section of the Properties window (AUD-14, made undoable by AUD-16): writes [value] into [sound]'s
 * `.meta` sidecar, registered with a GUID first when it has none. The settings apply from the sound's next play
 * (`AudioSystem` reads the sidecar again when it changes). Undo puts the previous sidecar back; the GUID created for a
 * sound without a sidecar stays, so references to it keep working. A failed write opens the error dialog.
 */
class SaveSoundImportSettingsCommand(
    private val sound: File,
    private val value: SoundImportSettings,
    private val registry: AssetRegistry?,
) : ReportsFailure {
    override val errorTitleKey = "error.save_sound_import.title"

    private var write: SaveConfigFileCommand? = null
    private var failure: String? = null

    override fun execute() {
        write = null
        failure = null
        val registry = registry
        if (registry == null) {
            failure = "${sound.absolutePath}: no project is open"
            return
        }
        val meta = AssetMeta.read(sound) ?: run {
            runCatching { registry.register(sound) }
            AssetMeta.read(sound)
        }
        if (meta == null) {
            failure = "${AssetMeta.sidecarOf(sound).absolutePath}: could not create the .meta file"
            return
        }
        val save = SaveConfigFileCommand(AssetMeta.sidecarOf(sound), AssetMeta.encode(value.sanitized().applyTo(meta)))
        save.execute()
        write = save
        if (!save.wasSuccessful()) failure = save.getFailureReason()
    }

    override fun undo() {
        val save = write ?: return
        if (save.wasSuccessful()) save.undo()
    }

    override fun wasSuccessful(): Boolean = write?.wasSuccessful() == true
    override fun getFailureReason(): String? = failure
    override fun getDisplayName(): String = "Sound Import Settings ${sound.name}"
    override fun getTargetName(): String? = sound.name
}
