package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.ContextMenu
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.contextPopupId
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.getComponent
import imgui.ImGui
import java.awt.Desktop
import java.io.File

class TexturesTab(
    stringManager: StringManager,
    private val engine: Engine,
) : AssetBrowserTab(engine.assetsManager, stringManager) {

    private val showModelTextures = imgui.type.ImBoolean(false)

    override fun visible(entries: List<BrowserEntry>): List<BrowserEntry> =
        if (showModelTextures.get()) entries else entries.filterNot { it.modelTexture }

    override fun renderToolbar() {
        if (entries.none { it.modelTexture }) return
        ImGui.checkbox(stringManager.label("lbl.asset_browser.show_model_textures"), showModelTextures)
        Tooltips.text(stringManager.getString("lbl.asset_browser.show_model_textures.tooltip"))
    }

    override fun renderFileItem(entry: BrowserEntry) {
        val file = entry.file
        val size = 80f
        val padding = 5f

        ImGui.beginGroup()
        val thumb = thumbnails.get(file)
        ImGui.pushID(file.absolutePath)
        if (thumb != null) {
            ImGui.imageButton("TextureItem", thumb.texId, size, size, 0f, 0f, 1f, 1f)
        } else {
            ImGui.button(if (thumbnails.state(file) is AsyncAssetCache.State.Failed) Icons.WINDOW_CLOSE else Icons.FILE_IMAGE, size, size)
        }
        Tooltips.always(file.name)
        UiProbe.item(null, file.name)

        if (ContextMenu.beginItem(contextPopupId("texture"))) {
            applyTextureItem(entry.path)
            ImGui.separator()
            if (stringManager.tipped(ImGui.menuItem("${Icons.EXTERNAL_LINK} ${stringManager.getString("context.asset_browser.open_external")}"), "context.asset_browser.open_external")) {
                Desktop.getDesktop().open(file)
            }
            if (stringManager.tipped(ImGui.menuItem("${Icons.FOLDER} ${stringManager.getString("context.asset_browser.show_in_folder")}"), "context.asset_browser.show_in_folder")) {
                Desktop.getDesktop().open(file.parentFile)
            }
            if (TextureImportSettings.isTexture(file)) propertiesItem(entry, engine.eventSystem)
            fileItems(entry, engine.eventSystem)
            ImGui.endPopup()
        }

        ImGui.popID()

        if (ImGui.beginDragDropSource()) {
            ImGui.setDragDropPayload("TEXTURE", entry.path)
            thumb?.let { ImGui.image(it.texId, size * 1.5f, size * 1.5f, 0f, 0f, 1f, 1f) }
            ImGui.text(file.name)
            thumb?.let { ImGui.textColored(0.7f, 0.7f, 0.7f, 1f, "${it.sourceWidth}x${it.sourceHeight}") }
            ImGui.endDragDropSource()
        }

        ImGui.textWrapped(file.name)
        ImGui.dummy(0f, padding)
        ImGui.endGroup()
    }

    private fun applyTextureItem(path: String) {
        val selected = engine.sceneManager.currentScene?.selectedGameObjects.orEmpty()
        val targets = selected.filter { it.getComponent<RenderComponent>() != null }
        val label = "${Icons.CHECK} ${stringManager.getString("context.asset_browser.apply_to_selected")}"
        val tooltip = "context.asset_browser.apply_texture.tooltip"
        if (applyItem(label, tooltip, "context.asset_browser.apply_texture.no_model", targets)) {
            EditorViews.objects.dropTexture(path, targets)
        }
    }

    private val thumbnails = AsyncAssetCache<File, ThumbnailPixels, TextureThumbnail>(
        io = { job -> engine.jobSystem.runIO { job() } },
        decode = { ThumbnailScaler.decode(it) },
        upload = { _, pixels -> ThumbnailScaler.upload(pixels) },
        dispose = { it.texture.close() },
        discard = { it.free() },
        uploadsPerFrame = UPLOADS_PER_FRAME,
    )

    override fun pumpPreviews() {
        thumbnails.pump()
    }

    override fun onProjectChanged() = thumbnails.clear()

    private companion object {
        const val UPLOADS_PER_FRAME = 4
    }
}
