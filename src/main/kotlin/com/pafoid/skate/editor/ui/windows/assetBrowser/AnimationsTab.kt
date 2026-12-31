package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.animation.AnimatorControllerCatalog
import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.ContextMenu
import com.pafoid.skate.editor.imgui.EditorToast
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.contextPopupId
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.systems.skeletonOf
import com.pafoid.skate.editor.ui.actions.EditorViews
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

        ImGui.button(Icons.FILM, size, size)
        if (ImGui.isItemHovered() && ImGui.isMouseDoubleClicked(0)) AnimationFiles.openerOf(entry)?.open?.invoke()
        Tooltips.always(file.name)
        UiProbe.item(null, file.name)

        if (ContextMenu.beginItem(contextPopupId("animation"))) {
            AnimationFiles.openerOf(entry)?.let { opener ->
                val label = "${Icons.FILM} ${stringManager.getString(opener.labelKey)}"
                if (stringManager.tipped(ImGui.menuItem(label), opener.labelKey)) opener.open()
                ImGui.separator()
            }
            if (!AnimatorControllerCatalog.isController(file.name)) applyAnimationItem(entry.path)
            if (stringManager.tipped(ImGui.menuItem("${Icons.FOLDER} ${stringManager.getString("context.asset_browser.show_in_folder")}"), "context.asset_browser.show_in_folder")) {
                Desktop.getDesktop().open(file.parentFile)
            }
            fileItems(entry, engine.eventSystem)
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
    
    private fun animationOf(path: String) = assetsManager.getAnimation(path)
        ?: runCatching { assetsManager.loadAnimationSync(path) }.getOrNull()

    private fun applyAnimationItem(path: String) {
        val targets = engine.sceneManager.currentScene?.selectedGameObjects.orEmpty().filter { skeletonOf(it) != null }
        val label = "${Icons.CHECK} ${stringManager.getString("context.asset_browser.apply_to_selected")}"
        val tooltip = "context.asset_browser.apply_animation.tooltip"
        if (applyItem(label, tooltip, "context.asset_browser.apply_animation.no_skeleton", targets)) {
            val animation = animationOf(path)
            if (animation != null) {
                EditorViews.objects.applyAnimation(animation, targets)
            } else {
                val message = stringManager.getString("toast.asset_browser.broken_animation", File(path).name)
                EditorToast.show(message, error = true)
            }
        }
        ImGui.separator()
    }
}
