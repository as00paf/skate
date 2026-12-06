package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import java.io.File

/**
 * Applies the model section of the Properties window (AST-46): writes [value] into [model]'s `.meta` sidecar
 * (registered with a GUID first when it has none), then [reimport]s the model (`AssetsManager.reimportModel`) so a
 * model on screen picks the settings up at once. Undo puts the previous sidecar back and reimports again; the GUID
 * created for a model without a sidecar stays, so references to it keep working. A failed write opens the error dialog.
 */
class SaveModelImportSettingsCommand(
    private val model: File,
    private val value: ModelImportSettings,
    private val registry: AssetRegistry?,
    private val reimport: (File) -> Boolean,
) : ReportsFailure {
    override val errorTitleKey = "error.save_model_import.title"

    private var write: SaveConfigFileCommand? = null
    private var failure: String? = null

    override fun execute() {
        write = null
        failure = null
        val registry = registry
        if (registry == null) {
            failure = "${model.absolutePath}: no project is open"
            return
        }
        val meta = AssetMeta.read(model) ?: run {
            runCatching { registry.register(model) }
            AssetMeta.read(model)
        }
        if (meta == null) {
            failure = "${AssetMeta.sidecarOf(model).absolutePath}: could not create the .meta file"
            return
        }
        val save = SaveConfigFileCommand(AssetMeta.sidecarOf(model), AssetMeta.encode(value.applyTo(meta)))
        save.execute()
        write = save
        if (save.wasSuccessful()) reimport(model) else failure = save.getFailureReason()
    }

    override fun undo() {
        val save = write ?: return
        if (!save.wasSuccessful()) return
        save.undo()
        reimport(model)
    }

    override fun wasSuccessful(): Boolean = write?.wasSuccessful() == true
    override fun getFailureReason(): String? = failure
    override fun getDisplayName(): String = "Model Import Settings ${model.name}"
    override fun getTargetName(): String? = model.name
}
