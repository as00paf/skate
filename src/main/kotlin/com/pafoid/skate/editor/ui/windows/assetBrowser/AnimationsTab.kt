package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.contextPopupId
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import java.awt.Desktop
import java.io.File

class AnimationsTab(
    private val engine: Engine,
    stringManager: StringManager,
) : AssetBrowserTab(engine.assetsManager, stringManager) {

    override fun renderFileItem(entry: BrowserEntry) {
        val file = entry.file
        val size = 80f
        val padding = 5f

        ImGui.beginGroup()

        ImGui.pushID(file.absolutePath)

        if (ImGui.button(Icons.FILM, size, size)) {
            previewAnimation(file)
        }
        Tooltips.always(file.name)
        UiProbe.item(null, file.name)

        if (ImGui.beginPopupContextItem(contextPopupId("animation"))) {
            if (stringManager.tipped(ImGui.menuItem("${Icons.PLAY} ${stringManager.getString("context.asset_browser.preview_animation")}"), "context.asset_browser.preview_animation")) {
                previewAnimation(file)
            }
            ImGui.separator()
            if (stringManager.tipped(ImGui.menuItem("${Icons.CHECK} ${stringManager.getString("context.asset_browser.apply_to_selected")}"), "context.asset_browser.apply_to_selected")) {
                applyAnimationToSelected(entry.path)
            }
            ImGui.separator()
            if (stringManager.tipped(ImGui.menuItem("${Icons.FOLDER} ${stringManager.getString("context.asset_browser.show_in_folder")}"), "context.asset_browser.show_in_folder")) {
                Desktop.getDesktop().open(file.parentFile)
            }
            ImGui.separator()
            if (stringManager.tipped(ImGui.menuItem("${Icons.INFO} ${stringManager.getString("context.asset_browser.properties")}"), "context.asset_browser.properties")) {
                engine.logger.logEditor("Animation: ${file.name}, Format: ${file.extension}, Path: ${file.absolutePath}")
            }
            EngineCopyMenu.items(stringManager, engine.eventSystem, entry)
            ImGui.endPopup()
        }
        
        ImGui.popID()

        if (ImGui.beginDragDropSource()) {
            ImGui.setDragDropPayload("ANIMATION", animationOf(entry.path))
            ImGui.text("${Icons.FILM} ${file.name}")
            ImGui.textColored(0.5f, 0.5f, 0.5f, 1f, stringManager.getString("lbl.asset_browser.drop_animation_hint"))
            ImGui.endDragDropSource()
        }

        ImGui.textWrapped(file.name)
        ImGui.dummy(0f, padding)
        ImGui.endGroup()
    }
    
    /** The clip in [file], loaded on first use (the browser lists files that are not loaded yet). */
    private fun animationOf(path: String) = assetsManager.getAnimation(path)
        ?: runCatching { assetsManager.loadAnimationSync(path) }.getOrNull()

    private fun previewAnimation(file: File) {
        engine.logger.logEditor("Preview animation: ${file.name} (not yet implemented)")
    }
    
    private fun applyAnimationToSelected(animationPath: String) {
        // Future enhancement: Apply animation to selected GameObject's Animator component
        engine.logger.logEditor("Apply animation to selected not yet implemented: $animationPath")
    }
}
