package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.events.EditorEvent
import com.pafoid.skate.editor.events.ViewportAction
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.events.SceneAction.CloseAllRequested
import com.pafoid.skate.engine.events.SceneAction.CloseOthersRequested
import com.pafoid.skate.engine.events.SceneAction.CloseRequested
import com.pafoid.skate.engine.events.SceneAction.CreateRequested
import com.pafoid.skate.engine.events.SceneAction.DeleteRequested
import com.pafoid.skate.engine.events.SceneAction.DuplicateAsTestRequested
import com.pafoid.skate.engine.events.SceneAction.SaveAsRequested
import com.pafoid.skate.engine.events.SceneAction.SaveRequested
import com.pafoid.skate.engine.events.SceneAction.SetTestRequested
import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiTabBarFlags
import imgui.flag.ImGuiTabItemFlags
import imgui.type.ImBoolean

class EditorScenesTabBar(
    private val eventSystem: EventSystem,
    private val stringManager: StringManager
) {
    private val closeModal = CloseSceneModal()
    private val tabSync = SceneTabSync()

    internal val renameModal = RenameSceneModal(stringManager, eventSystem)

    init {
        eventSystem.subscribe<EditorEvent.RenameScenePrompt> { renameModal.show(it.scene) }
    }

    private fun contextMenu(scene: Scene, test: Boolean, sceneManager: SceneManager) {
        if (ImGui.beginPopupContextItem(contextPopupId("sceneTab", scene.uId))) {
            // A prefab stage is named after its.prefab: greyed there.
            val renamable = scene.prefabSource == null
            if (stringManager.tipped(ImGui.menuItem("${Icons.EDIT} ${stringManager.getString("context.scene_tab.rename")}", null, false, renamable), "context.scene_tab.rename")) {
                eventSystem.publish(EditorEvent.RenameScenePrompt(scene))
            }
            ImGui.separator()
            if (stringManager.tipped(ImGui.menuItem("${Icons.SAVE} ${stringManager.getString("context.scene_tab.save")}"), "context.scene_tab.save")) {
                eventSystem.publish(SaveRequested(scene))
            }
            if (stringManager.tipped(ImGui.menuItem("${Icons.SAVE} ${stringManager.getString("context.scene_tab.save_as")}"), "context.scene_tab.save_as")) {
                eventSystem.publish(SaveAsRequested(scene))
            }
            ImGui.separator()
            val flagKey = if (test) "context.scene_tab.test_clear" else "context.scene_tab.test_set"
            val flaggable = scene.prefabSource == null
            if (stringManager.tipped(ImGui.menuItem("${Icons.FLASK} ${stringManager.getString(flagKey)}", null, test, flaggable), flagKey)) {
                eventSystem.publish(SetTestRequested(scene, !test))
            }
            if (stringManager.tipped(ImGui.menuItem("${Icons.CLONE} ${stringManager.getString("context.scene_tab.duplicate_test")}", null, false, flaggable), "context.scene_tab.duplicate_test")) {
                eventSystem.publish(DuplicateAsTestRequested(scene))
            }
            ImGui.separator()
            val canClose = sceneManager.openScenes.isNotEmpty()
            if (stringManager.tipped(ImGui.menuItem("${Icons.WINDOW_CLOSE} ${stringManager.getString("context.scene_tab.close")}", null, false, canClose), "context.scene_tab.close")) {
                if (scene.isDirty) closeModal.ask(scene) else eventSystem.publish(CloseRequested(scene))
            }
            if (stringManager.tipped(ImGui.menuItem("${Icons.WINDOW_CLOSE} ${stringManager.getString("context.scene_tab.close_others")}", null, false, canClose), "context.scene_tab.close_others")) {
                eventSystem.publish(CloseOthersRequested(scene))
            }
            if (stringManager.tipped(ImGui.menuItem("${Icons.WINDOW_CLOSE} ${stringManager.getString("context.scene_tab.close_all")}", null, false, canClose), "context.scene_tab.close_all")) {
                eventSystem.publish(CloseAllRequested)
            }
            ImGui.separator()
            if (stringManager.tipped(ImGui.menuItem("${Icons.TRASH} ${stringManager.getString("context.scene_tab.delete")}"), "context.scene_tab.delete")) {
                eventSystem.publish(DeleteRequested(scene))
            }
            ImGui.endPopup()
        }
    }

    fun render(sceneManager: SceneManager, isTestScene: (Scene) -> Boolean = { false }) {
        if (ImGui.beginTabBar("##EditorScenesTabBar", ImGuiTabBarFlags.Reorderable or ImGuiTabBarFlags.AutoSelectNewTabs)) {
            val openScenes = sceneManager.openScenes.toList()
            tabSync.beginFrame(sceneManager.currentScene)

            openScenes.forEachIndexed { index, scene ->
                val open = ImBoolean(true)
                var flags = ImGuiTabItemFlags.None
                if (scene.isDirty) {
                    flags = flags or ImGuiTabItemFlags.UnsavedDocument
                }
                // Follow switches made without a click (scripts, Stop's restore) so they never read as one
                if (tabSync.forceSelect(scene)) {
                    flags = flags or ImGuiTabItemFlags.SetSelected
                }

                val displayName = scene.name.replace(".scene", "", ignoreCase = true)
                    .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

                val test = isTestScene(scene)
                val label = if (test) "${Icons.FLASK} $displayName" else displayName
                if (test) ImGui.pushStyleColor(ImGuiCol.Text, ImGui.getColorU32(ImGuiCol.TextDisabled))
                val tabShown = ImGui.beginTabItem("$label###sceneTab_${scene.uId}", open, flags)
                if (test) ImGui.popStyleColor()
                if (tabShown) {
                    tabSync.onTabShown(scene)?.let { eventSystem.publish(ViewportAction.TabSelected(it)) }

                    contextMenu(scene, test, sceneManager)

                    ImGui.endTabItem()
                }

                if (!open.get()) {
                    if (scene.isDirty) closeModal.ask(scene) else eventSystem.publish(CloseRequested(scene))
                }
            }

            closeModal.render()
            renameModal.render()

            // A tab button, not a tab: a "+" tab stays selected until ImGui catches up with the new scene's tab a frame
            // later, so beginTabItem reported it twice and one click created two scenes.
            if (stringManager.tippedWith(ImGui.tabItemButton(Icons.PLUS, NEW_SCENE_BUTTON_FLAGS), "tooltip.scene_tab.new_scene")) {
                eventSystem.publish(CreateRequested)
            }

            ImGui.endTabBar()
        }
    }

    private companion object {
        const val NEW_SCENE_BUTTON_FLAGS = ImGuiTabItemFlags.Trailing or ImGuiTabItemFlags.NoTooltip
    }

    private inner class CloseSceneModal : EditorModal(stringManager, Icons.WINDOW_CLOSE) {
        private var scene: Scene? = null

        override val titleKey = "context.scene_tab.close_confirmation_title"

        fun ask(target: Scene) {
            scene = target
            open()
        }

        override fun content() {
            ImGui.pushTextWrapPos(ImGui.getFontSize() * 28f)
            ImGui.textWrapped(stringManager.getString("context.scene_tab.close_confirmation_message"))
            ImGui.popTextWrapPos()
        }

        override fun buttons() = listOf(
            FooterButton("btn.cancel", FooterButton.Role.CANCEL) { scene = null },
            FooterButton("context.scene_tab.close_discard", FooterButton.Role.DANGER) {
                scene?.let { eventSystem.publish(CloseRequested(it)) }
                scene = null
            },
        )
    }
}
