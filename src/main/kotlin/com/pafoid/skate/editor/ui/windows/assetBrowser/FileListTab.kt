package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.events.CityImportAction
import com.pafoid.skate.editor.events.FractureAction
import com.pafoid.skate.editor.events.WindowAction
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.contextPopupId
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.ui.windows.osm.CityImportWindow
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import java.awt.Desktop
import java.io.File

class FileListTab(
    val type: AssetFolder,
    assetsManager: AssetsManager,
    stringManager: StringManager,
    private val eventSystem: EventSystem? = null,
    private val cities: CityEntries? = null,
    private val modelThumbnails: ModelThumbnails? = null,
) : AssetBrowserTab(assetsManager, stringManager) {

    override fun pumpPreviews() {
        modelThumbnails?.beginFrame()
    }

    override fun onProjectChanged() {
        modelThumbnails?.clear()
    }

    override fun renderFileItem(entry: BrowserEntry) {
        val file = entry.file
        val size = TILE_SIZE
        ImGui.beginGroup()
        ImGui.pushID(file.absolutePath)
        val city = cities?.takeIf { it.isCity(file) && !entry.isEngineOnly }
        val icon = if (city != null) Icons.CITY else tileIcon(type, file)
        tileButton(city != null, file, icon, size)
        if (city != null && eventSystem != null && ImGui.isItemHovered() && ImGui.isMouseDoubleClicked(0)) open(file)
        Tooltips.always(entry.path)
        UiProbe.item(null, file.name)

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
            if (eventSystem != null && offersFracture(type, entry) &&
                stringManager.tipped(ImGui.menuItem("${Icons.CUBES} ${stringManager.getString("context.asset_browser.generate_fracture")}"), "context.asset_browser.generate_fracture")
            ) {
                eventSystem.publish(FractureAction.OpenGenerator(file))
            }
            if (city != null && eventSystem != null) {
                ImGui.separator()
                if (stringManager.tipped(ImGui.menuItem("${Icons.CITY} ${stringManager.getString("context.asset_browser.city.open")}"), "context.asset_browser.city.open")) {
                    open(file)
                }
                if (stringManager.tipped(ImGui.menuItem("${Icons.ARROW_ROTATE} ${stringManager.getString("context.asset_browser.city.regenerate")}"), "context.asset_browser.city.regenerate")) {
                    eventSystem.publish(CityImportAction.Regenerate(file))
                }
            }
            EngineCopyMenu.items(stringManager, eventSystem, entry)
            ImGui.endPopup()
        }
        ImGui.popID()

        if (ImGui.beginDragDropSource()) {
            ImGui.setDragDropPayload(PAYLOAD, entry.path)
            ImGui.text("$icon ${file.name}")
            ImGui.endDragDropSource()
        }

        val shownName = if (city != null) city.cityName(file) else file.name
        TileName.lines(shownName, size) { ImGui.calcTextSize(it).x }.forEach(ImGui::text)
        if (city?.isOutdated(file) == true) {
            MImGui.warningText(stringManager.getString("lbl.asset_browser.city.outdated"))
            Tooltips.show(stringManager, "lbl.asset_browser.city.outdated.tooltip")
        }
        ImGui.dummy(0f, 5f)
        ImGui.endGroup()
    }

    private fun tileButton(isCity: Boolean, file: File, icon: String, size: Float) {
        val isModel = !isCity && type == AssetFolder.MODELS &&
            file.extension.lowercase() in FileType.MODEL_3D.extensions
        val thumb = if (isModel) modelThumbnails?.get(file) else null
        if (thumb != null) {
            ImGui.imageButton("ModelItem", thumb.texId, size, size, 0f, 0f, 1f, 1f)
        } else {
            ImGui.button(icon, size, size)
        }
    }

    private fun open(snapshot: File) {
        val events = eventSystem ?: return
        events.publish(WindowAction.Show(CityImportWindow.NAME))
        events.publish(CityImportAction.Open(snapshot))
    }

    companion object {
        /** Drag payload of a file tile: its path, or its `engine:` reference when not copied. */
        const val PAYLOAD = "ASSET_PATH"

        private fun isFracture(file: File) = file.extension.lowercase() in FileType.FRACTURE.extensions

        fun tileIcon(type: AssetFolder, file: File): String = if (isFracture(file)) Icons.CUBES else AssetBrowserTabs.icon(type)

        /**
         * Create Fracture Data is offered on the project's model files in the Models tab (by extension: no FBX inspection
         * per frame); not on an engine default that is not copied, whose folder is the engine's.
         */
        fun offersFracture(type: AssetFolder, entry: BrowserEntry): Boolean =
            type == AssetFolder.MODELS && !entry.isEngineOnly && entry.file.extension.lowercase() in FileType.MODEL_3D.extensions
    }
}
