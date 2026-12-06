package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.ui.FontImportSettings
import java.io.File

/**
 * Applies the font section of the Properties window (GUI-22): writes [value] into [font]'s `.meta` sidecar, registered
 * with a GUID first when it has none. The settings apply the next time the font's atlas is generated. Undo puts the
 * previous sidecar back; the GUID created for a font without a sidecar stays. A failed write opens the error dialog.
 */
class SaveFontImportSettingsCommand(
    private val font: File,
    private val value: FontImportSettings,
    private val registry: AssetRegistry?,
) : ReportsFailure {
    override val errorTitleKey = "error.save_font_import.title"

    private var write: SaveConfigFileCommand? = null
    private var failure: String? = null

    override fun execute() {
        write = null
        failure = null
        val registry = registry
        if (registry == null) {
            failure = "${font.absolutePath}: no project is open"
            return
        }
        val meta = AssetMeta.read(font) ?: run {
            runCatching { registry.register(font) }
            AssetMeta.read(font)
        }
        if (meta == null) {
            failure = "${AssetMeta.sidecarOf(font).absolutePath}: could not create the .meta file"
            return
        }
        val save = SaveConfigFileCommand(AssetMeta.sidecarOf(font), AssetMeta.encode(value.sanitized().applyTo(meta)))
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
    override fun getDisplayName(): String = "Font Import Settings ${font.name}"
    override fun getTargetName(): String? = font.name
}
