package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.data.FileType
import com.pafoid.skate.editor.events.FractureAction
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.contextPopupId
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import java.awt.Desktop
import java.io.File

/**
 * A type tab with no preview of its own (EDT-69): Models, Materials, Scripts, Shaders, Fonts, Data and Items. Each
 * file is a tile with its type icon, its path as a tooltip, and Show in Folder / Copy Path; dragging it carries its
 * path (`ASSET_PATH`). The search, empty states and empty-space menu are the shared ones of [AssetBrowserTab].
 * A model in the Models tab also offers Create Fracture Data (EDT-154), published on [eventSystem]; its `.skfracture`
 * shows beside it with its own icon.
 */
class FileListTab(
    val type: AssetFolder,
    assetsManager: AssetsManager,
    stringManager: StringManager,
    private val eventSystem: EventSystem? = null,
) : AssetBrowserTab(assetsManager, stringManager) {

    override fun renderFileItem(entry: BrowserEntry) {
        val file = entry.file
        val size = 80f
        ImGui.beginGroup()
        ImGui.pushID(file.absolutePath)
        ImGui.button(tileIcon(type, file), size, size)
        Tooltips.always(entry.path)

        if (ImGui.beginPopupContextItem(contextPopupId("asset_file"))) {
            if (stringManager.tipped(ImGui.menuItem("${Icons.FOLDER} ${stringManager.getString("context.asset_browser.show_in_folder")}"), "context.asset_browser.show_in_folder")) {
                runCatching { if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(file.parentFile) }
            }
            if (stringManager.tipped(ImGui.menuItem("${Icons.COPY} ${stringManager.getString("context.project.copy_path")}"), "context.project.copy_path")) {
                ImGui.setClipboardText(entry.path)
            }
            if (eventSystem != null && offersFracture(type, entry) &&
                stringManager.tipped(ImGui.menuItem("${Icons.CUBES} ${stringManager.getString("context.asset_browser.create_fracture")}"), "context.asset_browser.create_fracture")
            ) {
                eventSystem.publish(FractureAction.CreateFromModel(file))
            }
            ImGui.endPopup()
        }
        ImGui.popID()

        if (ImGui.beginDragDropSource()) {
            ImGui.setDragDropPayload(PAYLOAD, entry.path)
            ImGui.text("${tileIcon(type, file)} ${file.name}")
            ImGui.endDragDropSource()
        }

        ImGui.textWrapped(file.name)
        ImGui.dummy(0f, 5f)
        ImGui.endGroup()
    }

    companion object {
        /** Drag payload of a file tile: its path, or its `engine:` reference when not copied. */
        const val PAYLOAD = "ASSET_PATH"

        private fun isFracture(file: File) = file.extension.lowercase() in FileType.FRACTURE.extensions

        /** The tab's icon, except for a fracture file among the models. */
        fun tileIcon(type: AssetFolder, file: File): String = if (isFracture(file)) Icons.CUBES else AssetBrowserTabs.icon(type)

        /**
         * Create Fracture Data is offered on the project's model files in the Models tab (by extension: no FBX inspection
         * per frame); not on an engine default that is not copied, whose folder is the engine's.
         */
        fun offersFracture(type: AssetFolder, entry: BrowserEntry): Boolean =
            type == AssetFolder.MODELS && !entry.isEngineOnly && entry.file.extension.lowercase() in FileType.MODEL_3D.extensions
    }
}
