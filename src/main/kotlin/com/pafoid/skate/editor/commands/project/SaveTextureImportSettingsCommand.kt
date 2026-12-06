package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import java.io.File

/**
 * Applies the texture section of the Properties window (AST-45): writes [value] into [texture]'s `.meta` sidecar
 * (registered with a GUID first when it has none), then [reimport]s the texture (`AssetsManager.reimportTexture`) so a
 * texture on screen picks the settings up at once. Undo puts the previous sidecar back and reimports again; the GUID
 * created for a texture without a sidecar stays, so references to it keep working. A failed write opens the error dialog.
 */
class SaveTextureImportSettingsCommand(
    private val texture: File,
    private val value: TextureImportSettings,
    private val registry: AssetRegistry?,
    private val reimport: (File) -> Boolean,
) : ReportsFailure {
    override val errorTitleKey = "error.save_texture_import.title"

    private var write: SaveConfigFileCommand? = null
    private var failure: String? = null

    override fun execute() {
        write = null
        failure = null
        val registry = registry
        if (registry == null) {
            failure = "${texture.absolutePath}: no project is open"
            return
        }
        val meta = AssetMeta.read(texture) ?: run {
            runCatching { registry.register(texture) }
            AssetMeta.read(texture)
        }
        if (meta == null) {
            failure = "${AssetMeta.sidecarOf(texture).absolutePath}: could not create the .meta file"
            return
        }
        val save = SaveConfigFileCommand(AssetMeta.sidecarOf(texture), AssetMeta.encode(value.applyTo(meta)))
        save.execute()
        write = save
        if (save.wasSuccessful()) reimport(texture) else failure = save.getFailureReason()
    }

    override fun undo() {
        val save = write ?: return
        if (!save.wasSuccessful()) return
        save.undo()
        reimport(texture)
    }

    override fun wasSuccessful(): Boolean = write?.wasSuccessful() == true
    override fun getFailureReason(): String? = failure
    override fun getDisplayName(): String = "Texture Import Settings ${texture.name}"
    override fun getTargetName(): String? = texture.name
}
