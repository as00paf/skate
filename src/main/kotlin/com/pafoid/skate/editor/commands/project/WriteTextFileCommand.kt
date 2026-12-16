package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.audio.SoundImportSettings
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.ui.FontImportSettings
import java.io.File

/**
 * Writes [text] to [file] and undoes by restoring the previous text, or deleting the file when it did not exist.
 * [text] runs at execute time and may [refuse] with a message; any other exception is reported with the file's path.
 * [afterChange] runs after each successful write and each undo (reload a material, reimport a texture).
 */
open class WriteTextFileCommand(
    private val file: File,
    override val errorTitleKey: String,
    private val targetName: String = file.name,
    private val afterChange: () -> Unit = {},
    private val text: () -> String,
) : ReportsFailure {
    private var previous: String? = null
    private var existed = false
    private var succeeded = false
    private var failure: String? = null

    override fun execute() {
        succeeded = false
        failure = null
        try {
            val content = text()
            existed = file.exists()
            previous = if (existed) file.readText() else null
            file.parentFile?.mkdirs()
            file.writeText(content)
            succeeded = true
        } catch (e: Refused) {
            failure = e.message
        } catch (e: Exception) {
            failure = "${file.absolutePath}: ${e.message ?: e.javaClass.simpleName}"
        }
        if (succeeded) afterChange()
    }

    override fun undo() {
        if (!succeeded) return
        if (existed) file.writeText(previous.orEmpty()) else file.delete()
        afterChange()
    }

    override fun wasSuccessful(): Boolean = succeeded
    override fun getFailureReason(): String? = failure
    override fun getDisplayName(): String = "${javaClass.simpleName} $targetName"
    override fun getTargetName(): String? = targetName
}

private class Refused(message: String) : Exception(message)

/** Stops a [WriteTextFileCommand] before it writes, with [message] as the failure reason. */
private fun refuse(message: String): Nothing = throw Refused(message)

class SaveConfigFileCommand(file: File, text: String) : WriteTextFileCommand(file, "error.save_config.title", text = { text })

class SaveScriptCommand(file: File, text: String) : WriteTextFileCommand(file, "error.save_script.title", text = { text })

/**
 * Applies the `.skmat` file inspector's edits: writes [text] to [file], then [reload]s the objects linked to it, on
 * execute and on undo, so the scene always shows what the file holds.
 */
class SaveMaterialFileCommand(file: File, text: String, reload: () -> Unit) :
    WriteTextFileCommand(file, "error.save_material.title", afterChange = reload, text = { text })

/**
 * Applies an import section of the Properties window: writes the settings [apply] puts into [asset]'s `.meta` sidecar,
 * registered with a GUID first when it has none, then [reimport]s the asset (when given) so what is on screen picks the
 * settings up at once.
 */
open class SaveImportSettingsCommand(
    asset: File,
    registry: AssetRegistry?,
    errorTitleKey: String,
    reimport: ((File) -> Boolean)? = null,
    apply: (AssetMeta) -> AssetMeta,
) : WriteTextFileCommand(AssetMeta.sidecarOf(asset), errorTitleKey, asset.name, { reimport?.invoke(asset) }, {
    if (registry == null) refuse("${asset.absolutePath}: no project is open")
    val meta = AssetMeta.read(asset) ?: run {
        runCatching { registry.register(asset) }
        AssetMeta.read(asset)
    } ?: refuse("${AssetMeta.sidecarOf(asset).absolutePath}: could not create the .meta file")
    AssetMeta.encode(apply(meta))
})

class SaveFontImportSettingsCommand(font: File, value: FontImportSettings, registry: AssetRegistry?) :
    SaveImportSettingsCommand(font, registry, "error.save_font_import.title", apply = { value.sanitized().applyTo(it) })

class SaveSoundImportSettingsCommand(sound: File, value: SoundImportSettings, registry: AssetRegistry?) :
    SaveImportSettingsCommand(sound, registry, "error.save_sound_import.title", apply = { value.sanitized().applyTo(it) })

/** Reimports through `AssetsManager.reimportTexture`. */
class SaveTextureImportSettingsCommand(texture: File, value: TextureImportSettings, registry: AssetRegistry?, reimport: (File) -> Boolean) :
    SaveImportSettingsCommand(texture, registry, "error.save_texture_import.title", reimport, { value.applyTo(it) })

/** Reimports through `AssetsManager.reimportModel`. */
class SaveModelImportSettingsCommand(model: File, value: ModelImportSettings, registry: AssetRegistry?, reimport: (File) -> Boolean) :
    SaveImportSettingsCommand(model, registry, "error.save_model_import.title", reimport, { value.applyTo(it) })
