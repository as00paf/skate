package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.KeepsChangedFiles
import com.pafoid.skate.editor.operations.OpKind
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.audio.SoundImportSettings
import com.pafoid.skate.engine.ui.FontImportSettings
import java.io.File

open class WriteTextFileCommand(
    private val file: File,
    override val errorTitleKey: String,
    private val targetName: String = file.name,
    private val afterChange: () -> Unit = {},
    private val text: () -> String,
) : Command, KeepsChangedFiles {
    private var edits: FileEdits? = null
    private var succeeded = false
    private var failure: String? = null

    override val keptFiles: List<File> get() = edits?.keptFiles.orEmpty()

    override fun execute() {
        if (edits?.isStillKept == true) return
        succeeded = false
        failure = null
        try {
            val content = text()
            val made = FileEdits.before(file)
            file.parentFile?.mkdirs()
            file.writeText(content)
            made.written()
            edits = made
            succeeded = true
        } catch (e: Refused) {
            failure = e.message
        } catch (e: Exception) {
            failure = "${file.absolutePath}: ${e.message ?: e.javaClass.simpleName}"
        }
        if (succeeded) {
            afterChange()
            edits?.written()
        }
    }

    override fun undo() {
        if (!succeeded) return
        if (edits?.undo() == true) afterChange()
    }

    override fun wasSuccessful(): Boolean = succeeded
    override fun getFailureReason(): String? = failure
    override fun getTargetName(): String? = targetName
}

private class Refused(message: String) : Exception(message)

private fun refuse(message: String): Nothing = throw Refused(message)

class SaveConfigFileCommand(file: File, text: String) : WriteTextFileCommand(file, "error.save_config.title", text = { text })

class SaveScriptCommand(file: File, text: String) :
    WriteTextFileCommand(file, "error.save_script.title", text = { text }) {
    override val opKind: OpKind get() = OpKind.FILE
}

class SaveSurfaceCommand(file: File, text: String, reload: () -> Unit) :
    WriteTextFileCommand(file, "error.save_config.title", afterChange = reload, text = { text })

class SaveMaterialFileCommand(file: File, text: String, reload: () -> Unit) :
    WriteTextFileCommand(file, "error.save_material.title", afterChange = reload, text = { text })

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

class SaveTextureImportSettingsCommand(texture: File, value: TextureImportSettings, registry: AssetRegistry?, reimport: (File) -> Boolean) :
    SaveImportSettingsCommand(texture, registry, "error.save_texture_import.title", reimport, { value.applyTo(it) })

class SaveModelImportSettingsCommand(model: File, value: ModelImportSettings, registry: AssetRegistry?, reimport: (File) -> Boolean) :
    SaveImportSettingsCommand(model, registry, "error.save_model_import.title", reimport, { value.applyTo(it) })
