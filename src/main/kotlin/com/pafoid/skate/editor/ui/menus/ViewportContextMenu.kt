package com.pafoid.skate.editor.ui.menus

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.imgui.ContextMenu
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.data.UiConstants.CONTENT_AREA_START_Y
import com.pafoid.skate.editor.imgui.data.UiConstants.TOOLBAR_HEIGHT
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.ui.actions.EditorActions
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.MenuTarget
import com.pafoid.skate.editor.ui.windows.scene.PlacementTools
import com.pafoid.skate.editor.ui.windows.scene.PlacementWindow
import com.pafoid.skate.engine.assets.prefab.PrefabCategory
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.Scene
import imgui.ImGui
import imgui.ImVec2
import org.joml.Vector3f

class ViewportContextMenu(
    private val stringManager: StringManager,
    private val placeUnderMouse: (Scene) -> Vector3f? = { null },
) {
    private var openedAt: Vector3f? = null

    fun render(windowPos: ImVec2, scene: Scene?) {
        val mousePos = ImGui.getMousePos()
        val relativeMouseY = mousePos.y - windowPos.y

        if (relativeMouseY < CONTENT_AREA_START_Y && !ImGui.isPopupOpen(POPUP_ID)) return

        ImGui.setCursorPos(windowPos.x, windowPos.y + TOOLBAR_HEIGHT)

        if (ContextMenu.beginWindow(POPUP_ID)) {
            if (ImGui.isWindowAppearing()) openedAt = scene?.let(placeUnderMouse)
            ImGui.text(stringManager.getString("context.viewport.title"))
            ImGui.separator()

            renderCreateItems(scene)
            ImGui.separator()
            renderObjectManipulationMenu(scene)

            ImGui.endPopup()
        }
    }

    fun renderCreateItems(scene: Scene?) {
        val target = MenuTarget(scene, place = openedAt)
        MenuItems.render(stringManager, EditorActions.get(EditorActions.CREATE_EMPTY), target, icon = Icons.PLUS)

        submenu("context.viewport.create_3d_object", Icons.CUBE, EditorActions.GROUP_3D, target)
        submenu("context.viewport.create_light", Icons.SUN, EditorActions.GROUP_LIGHT, target)

        UiCreateMenu.render(stringManager, null)

        MenuItems.render(stringManager, EditorActions.get(EditorActions.CREATE_CAMERA), target, icon = Icons.CAMERA)
        val drivingPath = EditorActions.get(EditorActions.CREATE_DRIVING_PATH)
        MenuItems.render(stringManager, drivingPath, target, icon = drivingPath.icon)

        ImGui.separator()

        if (ImGui.beginMenu(stringManager.label("context.viewport.create_obstacle", "${Icons.GEAR} "))) {
            PrefabCategory.entries.filter { it != PrefabCategory.PLAYER }.forEach { category ->
                if (ImGui.beginMenu(stringManager.getString("lbl.prefabs.${category.name.lowercase()}"))) {
                    EditorActions.group("${EditorActions.GROUP_PREFAB}.${category.name.lowercase()}").forEach {
                        MenuItems.render(stringManager, it, target, SPAWN_TOOLTIP, tooltipOnly = true)
                    }
                    ImGui.endMenu()
                }
            }
            ImGui.endMenu()
        }
    }

    private fun submenu(labelKey: String, icon: String, group: String, target: MenuTarget) {
        val open = ImGui.beginMenu(stringManager.label(labelKey, "$icon "))
        UiProbe.item(labelKey, stringManager.getString(labelKey))
        if (!open) return
        EditorActions.group(group).forEach { MenuItems.render(stringManager, it, target) }
        ImGui.endMenu()
    }

    private fun renderObjectManipulationMenu(scene: Scene?) {
        val selectedObject = scene?.selectedGameObject
        val hasSelection = selectedObject != null

        if (stringManager.tipped(ImGui.menuItem("${Icons.EYE} ${stringManager.getString("context.viewport.focus_selected")}", EditorShortcuts.FOCUS.display(), false, hasSelection), "context.viewport.focus_selected", EditorShortcuts.FOCUS)) {
            EditorActions.runIfEnabled("viewport.focus_selected")
        }
        if (stringManager.tipped(ImGui.menuItem("${Icons.EXPAND} ${stringManager.getString("context.viewport.frame_all")}", EditorShortcuts.FRAME_ALL.display(), false, scene != null), "context.viewport.frame_all", EditorShortcuts.FRAME_ALL)) {
            EditorActions.runIfEnabled("viewport.frame_all")
        }
        if (stringManager.tipped(ImGui.menuItem("${Icons.ARROW_ROTATE} ${stringManager.getString("context.viewport.reset_camera")}", EditorShortcuts.CAMERA_RESET.display()), "context.viewport.reset_camera", EditorShortcuts.CAMERA_RESET)) {
            EditorActions.runIfEnabled("viewport.reset_camera")
        }

        ImGui.separator()

        if (stringManager.tipped(ImGui.menuItem("${Icons.CLONE} ${stringManager.getString("context.viewport.duplicate")}", EditorShortcuts.DUPLICATE.display(), false, hasSelection), "context.viewport.duplicate", EditorShortcuts.DUPLICATE)) {
            selectedObject?.let { EditorViews.objects.duplicate(it) }
        }
        val createPrefab = EditorActions.get(EditorActions.CREATE_PREFAB)
        MenuItems.render(stringManager, createPrefab, MenuTarget(scene), icon = createPrefab.icon)
        if (stringManager.tipped(ImGui.menuItem("${Icons.ARROW_DOWN} ${stringManager.getString("context.viewport.drop_to_surface")}", "", false, hasSelection), "context.viewport.drop_to_surface")) {
            scene?.let { PlacementTools.editor?.dropToSurface(it.selectedGameObjects) }
        }
        if (stringManager.tipped(ImGui.menuItem("${Icons.RULER} ${stringManager.getString("context.viewport.placement")}"), "context.viewport.placement")) {
            EditorViews.windows.show(PlacementWindow.NAME)
        }
        if (stringManager.tipped(ImGui.menuItem("${Icons.PASTE} ${stringManager.getString("context.viewport.paste")}", EditorShortcuts.PASTE.display(), false, scene != null), "context.viewport.paste", EditorShortcuts.PASTE)) {
            EditorViews.objects.paste()
        }

        ImGui.separator()

        if (stringManager.tipped(ImGui.menuItem("${Icons.TRASH} ${stringManager.getString("context.viewport.delete")}", EditorShortcuts.DELETE.display(), false, hasSelection), "context.viewport.delete", EditorShortcuts.DELETE)) {
            scene?.let { s -> selectedObject?.let { EditorViews.objects.delete(it, s) } }
        }
    }

    private companion object {
        const val POPUP_ID = "ViewportContextMenu"
        const val SPAWN_TOOLTIP = "context.viewport.spawn_prefab.tooltip"
    }
}
