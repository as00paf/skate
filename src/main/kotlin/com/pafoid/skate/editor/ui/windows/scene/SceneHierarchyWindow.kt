package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.data.EditorFocus
import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.data.KeyCombo
import com.pafoid.skate.editor.events.TerrainAction
import com.pafoid.skate.editor.events.ViewportAction
import com.pafoid.skate.editor.events.ViewportAction.Delete
import com.pafoid.skate.editor.events.ViewportAction.Duplicate
import com.pafoid.skate.editor.events.ViewportAction.GameObjectSelected
import com.pafoid.skate.editor.events.ViewportAction.PasteClipboard
import com.pafoid.skate.editor.events.ViewportAction.RenameGameObject
import com.pafoid.skate.editor.events.ViewportAction.Reparent
import com.pafoid.skate.editor.events.ViewportAction.ToggleLock
import com.pafoid.skate.editor.events.ViewportAction.ToggleVisibility
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.PlayModeIndicator
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.WindowHeader
import com.pafoid.skate.editor.imgui.contextPopupId
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.systems.SelectionLogic
import com.pafoid.skate.editor.terrain.TerrainEditing
import com.pafoid.skate.editor.ui.actions.ActionContext
import com.pafoid.skate.editor.ui.actions.EditorActions
import com.pafoid.skate.editor.ui.actions.MenuTarget
import com.pafoid.skate.editor.ui.handlers.TerrainActionHandler
import com.pafoid.skate.editor.ui.menus.MenuItems
import com.pafoid.skate.editor.ui.menus.UiCreateMenu
import com.pafoid.skate.editor.ui.menus.ViewportContextMenu
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.events.SceneAction
import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiCond
import imgui.flag.ImGuiFocusedFlags
import imgui.flag.ImGuiInputTextFlags
import imgui.flag.ImGuiPopupFlags
import imgui.flag.ImGuiTableColumnFlags
import imgui.flag.ImGuiTableFlags
import imgui.flag.ImGuiTreeNodeFlags
import imgui.type.ImString
import org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER
import org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE
import org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT
import org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_CONTROL
import org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_DOWN
import org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_UP
import org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT
import org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_CONTROL

private const val SPECIAL_UID_SCENE_RENAME = -999
private const val NAME_COLUMN_MAX_WIDTH = 480f
private const val TABLE_FLAGS = ImGuiTableFlags.BordersInnerH or ImGuiTableFlags.Resizable or ImGuiTableFlags.ScrollY

class SceneHierarchyWindow(
    val engine: Engine,
    private val hasProject: () -> Boolean = { true },
) : EditorWindow("window.hierarchy", true) {
    private val sceneManager = engine.sceneManager
    private val eventSystem = engine.eventSystem
    private val stringManager = engine.stringManager

    internal val searchQuery = ImString(256)
    private var hiddenAncestors = 0
    private var isLinked = false

    private var editingObjUid: Int? = null
    private val editNameStr = ImString(128)
    private var focusEditInput = false

    /** Open or close requests from Left/Right, applied to the node on its next draw. */
    private val forcedOpen = mutableMapOf<Int, Boolean>()

    private var scrollToUid: Int? = null
    private val expandedNodes = mutableSetOf<Int>()
    private var flatObjectList: List<GameObject> = emptyList()

    /** Rows in the order they were drawn (open nodes only); last frame's order is the Shift-click range. */
    private var drawnRows = mutableListOf<GameObject>()
    private var lastDrawnRows: List<GameObject> = emptyList()

    /** Rows drawn last frame (tests). Runtime-only objects (terrain scatter) are never rows. */
    internal val drawnRowsLastFrame: List<GameObject> get() = lastDrawnRows

    internal var tableScrollLastFrame = 0f to 0f
        private set

    /** Where the last plain or Ctrl click landed: one end of a Shift range. */
    private var selectionAnchor: GameObject? = null

    /**
     * A plain click on an object already in a multi-selection selects only it when the mouse is released without a
     * drag, so the whole selection can still be dragged onto a new parent.
     */
    private var pendingSingleClick: GameObject? = null

    private val createMenu = ViewportContextMenu(stringManager, eventSystem)

    override val icon: String = Icons.SITEMAP
    override val relatedWindows = listOf("window.properties", "window.game_viewport")

    init {
        // F2: rename the selected object inline, wherever the shortcut was pressed.
        eventSystem.subscribe<ViewportAction.StartRename> { event ->
            isOpen.set(true)
            startRename(event.gameObject)
        }
    }

    override fun imgui() {
        val scene = sceneManager.currentScene
        beginWindow(stringManager, closable = false)
        header(stringManager, scene?.let { s -> { toolbar(s) } })
        PlayModeIndicator.banner(stringManager, PlayModeIndicator.mode(engine), this)
        if (scene == null) {
            if (hasProject()) {
                EmptyState.noScene(stringManager)
            } else {
                EmptyState.noProject(stringManager, eventSystem)
            }
            ImGui.end()
            return
        }

        val sceneName = scene.name
        val headerLabel = "${Icons.FOLDER_OPEN} ${stringManager.getString("lbl.hierarchy.scene")}: $sceneName"
        ImGui.text(headerLabel)
        // Dropping an object on the scene header makes it top-level.
        if (ImGui.beginDragDropTarget()) {
            ImGui.acceptDragDropPayload<Int>("GAMEOBJECT_UID")?.let { uid ->
                engine.gameObjectManager.getGameObject(uid)?.let { eventSystem.publish(Reparent(it, scene)) }
            }
            ImGui.endDragDropTarget()
        }
        // A prefab stage saves to its.prefab: no scene rename, and a line saying what Save does.
        val prefab = scene.prefabSource
        if (prefab == null) {
            ImGui.sameLine(ImGui.getContentRegionAvailX() - 30f)
            if (ImGui.button("${Icons.EDIT}##RenameScene")) {
                startSceneRename(scene)
            }
            Tooltips.text(stringManager.getString("tooltip.hierarchy.rename_scene"))
        } else {
            ImGui.textWrapped(stringManager.getString("inspector.prefab.stage", prefab.file.name))
        }

        if (editingObjUid == SPECIAL_UID_SCENE_RENAME) {
            ImGui.setKeyboardFocusHere()
            ImGui.inputText("##RenameSceneInput", editNameStr, ImGuiInputTextFlags.EnterReturnsTrue or ImGuiInputTextFlags.AutoSelectAll)
            if (ImGui.isItemFocused() || focusEditInput) {
                ImGui.setKeyboardFocusHere()
                focusEditInput = false
            }
            if (ImGui.isKeyPressed(GLFW_KEY_ESCAPE)) {
                editingObjUid = null
            }
            if (ImGui.isKeyPressed(GLFW_KEY_ENTER) || ImGui.isItemActivated()) {
                finishSceneRename(scene)
            }
        }

        ImGui.separator()

        handleWindowNavigation()

        val filter = searchQuery.get()
        val wide = ImGui.getContentRegionAvailX() > NAME_COLUMN_MAX_WIDTH + 2 * 24f + 80f
        val tableId = if (wide) "HierarchyTableWide" else "HierarchyTable"

        rebuildFlatList(scene)

        if (scene.persistentChildren.none { it.isTopLevel }) {
            EmptyState.render(stringManager, Icons.CUBE, "empty.hierarchy", "empty.hierarchy.hint",
                listOf(
                    EmptyState.Action("empty.hierarchy.create", Icons.PLUS) {
                        EditorActions.runIfEnabled(EditorActions.CREATE_EMPTY, ActionContext(MenuTarget(scene)))
                    },
                ),
            )
        } else if (filter.isNotEmpty() && flatObjectList.none { it.name.contains(filter, ignoreCase = true) }) {
            EmptyState.noResults(stringManager) { searchQuery.set("") }
        } else if (ImGui.beginTable(tableId, 3, TABLE_FLAGS)) {
            // A wide window keeps the eye and padlock next to the names instead of at the far edge.
            val nameFlags = if (wide) ImGuiTableColumnFlags.WidthFixed else ImGuiTableColumnFlags.WidthStretch
            val nameWidth = if (wide) NAME_COLUMN_MAX_WIDTH else 0f
            ImGui.tableSetupColumn(stringManager.getString("tbl.hierarchy.name"), nameFlags, nameWidth)
            ImGui.tableSetupColumn(stringManager.getString("tbl.hierarchy.visibility"), ImGuiTableColumnFlags.WidthFixed, 24f)
            ImGui.tableSetupColumn(stringManager.getString("tbl.hierarchy.lock"), ImGuiTableColumnFlags.WidthFixed, 24f)
            drawnRows.clear()

            scene.persistentChildren.toList().forEach { obj ->
                if (obj.isTopLevel) {
                    doTreeNode(obj, filter)
                }
            }
            lastDrawnRows = drawnRows.toList()
            tableScrollLastFrame = ImGui.getScrollY() to ImGui.getScrollMaxY()
            ImGui.endTable()
        } else {
            lastDrawnRows = emptyList()
        }
        emptySpaceMenu(scene)

        ImGui.end()
    }

    private fun toolbar(scene: Scene) {
        ImGui.pushItemWidth(ImGui.getContentRegionAvailX() - WindowHeader.trailingWidth(Icons.PLUS, Icons.CROSSHAIRS, Icons.LINK))
        ImGui.inputTextWithHint("##Search", "${Icons.SEARCH} ${stringManager.getString("lbl.hierarchy.search")}", searchQuery)
        // UI scripts filter a long tree to reach a row below the fold: `window.hierarchy/lbl.hierarchy.search`.
        UiProbe.item("lbl.hierarchy.search", stringManager.getString("lbl.hierarchy.search"), value = searchQuery.get())
        ImGui.popItemWidth()

        ImGui.sameLine()
        if (stringManager.tippedWith(ImGui.button(Icons.PLUS), "tooltip.hierarchy.add_gameobject")) {
            EditorActions.runIfEnabled(EditorActions.CREATE_EMPTY, ActionContext(MenuTarget(scene)))
        }

        ImGui.sameLine()
        val canReveal = HierarchyReveal.ancestorsToOpen(scene, scene.selectedGameObject) != null
        if (!canReveal) ImGui.beginDisabled()
        val reveal = stringManager.tippedWith(
            ImGui.button(Icons.CROSSHAIRS),
            if (canReveal) "tooltip.hierarchy.reveal_selected" else "tooltip.hierarchy.reveal_selected.none",
        )
        if (!canReveal) ImGui.endDisabled()
        if (reveal) revealSelected(scene)

        ImGui.sameLine()
        if (isLinked) {
            ImGui.pushStyleColor(ImGuiCol.Button, ImGui.getColorU32(ImGuiCol.ButtonActive))
        }
        val linkClicked = stringManager.tippedWith(ImGui.button(Icons.LINK), "tooltip.hierarchy.link_selection")
        if (linkClicked) {
            isLinked = !isLinked
        }
        if (isLinked) {
            ImGui.popStyleColor()
        }
    }

    private fun emptySpaceMenu(scene: Scene) {
        if (!ImGui.beginPopupContextWindow("##hierarchy_empty_space", ImGuiPopupFlags.MouseButtonRight or ImGuiPopupFlags.NoOpenOverItems)) return
        if (ImGui.beginMenu(stringManager.label("context.hierarchy.create", "${Icons.PLUS} "))) {
            createMenu.renderCreateItems(scene)
            ImGui.endMenu()
        }
        if (stringManager.tipped(ImGui.menuItem("${Icons.PASTE} ${stringManager.getString("context.viewport.paste")}", EditorShortcuts.PASTE.display()), "context.viewport.paste", EditorShortcuts.PASTE)) {
            eventSystem.publish(PasteClipboard())
        }
        ImGui.separator()
        if (stringManager.tipped(ImGui.menuItem("${Icons.EXPAND} ${stringManager.getString("context.hierarchy.expand_all")}"), "context.hierarchy.expand_all")) {
            expandAll(scene)
        }
        if (stringManager.tipped(ImGui.menuItem("${Icons.ARROW_UP} ${stringManager.getString("context.hierarchy.collapse_all")}"), "context.hierarchy.collapse_all")) {
            collapseAll(scene)
        }
        ImGui.separator()
        // A prefab stage cannot be renamed: the item stays, greyed, so the menu does not jump.
        val renamable = scene.prefabSource == null
        if (stringManager.tipped(ImGui.menuItem("${Icons.EDIT} ${stringManager.getString("context.hierarchy.rename_scene")}", null, false, renamable), "context.hierarchy.rename_scene")) {
            startSceneRename(scene)
        }
        ImGui.endPopup()
    }

    /**
     * Navigation-only keyboard shortcuts, live only while the hierarchy is focused and no text field is being edited:
     * the selection follows Up/Down/PageUp/PageDown/Home/End over the visible rows, Left/Right collapse and expand (or
     * step to the parent / first child).
     */
    private fun handleWindowNavigation() {
        if (!ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows)) return

        // Up, Down, Home and End come from the Key Bindings window; while focused, the hierarchy owns them (Home does
        // not also reset the camera).
        val keys = linkedMapOf(
            EditorShortcuts.NAVIGATE_UP.combo() to HierarchyKeyNavigation.Key.UP,
            EditorShortcuts.NAVIGATE_DOWN.combo() to HierarchyKeyNavigation.Key.DOWN,
            EditorShortcuts.SELECT_FIRST.combo() to HierarchyKeyNavigation.Key.HOME,
            EditorShortcuts.SELECT_LAST.combo() to HierarchyKeyNavigation.Key.END,
            KeyCombo(GLFW_KEY_PAGE_UP) to HierarchyKeyNavigation.Key.PAGE_UP,
            KeyCombo(GLFW_KEY_PAGE_DOWN) to HierarchyKeyNavigation.Key.PAGE_DOWN,
            KeyCombo(GLFW_KEY_LEFT) to HierarchyKeyNavigation.Key.LEFT,
            KeyCombo(GLFW_KEY_RIGHT) to HierarchyKeyNavigation.Key.RIGHT,
        )
        EditorFocus.claim(*keys.keys.toTypedArray())
        if (editingObjUid != null || ImGui.isAnyItemActive()) return

        val ctrlDown = ImGui.isKeyDown(GLFW_KEY_LEFT_CONTROL) || ImGui.isKeyDown(GLFW_KEY_RIGHT_CONTROL)
        if (ctrlDown) return
        val key = keys.entries.firstOrNull { (combo, _) -> combo.isBound && ImGui.isKeyPressed(combo.key) }?.value ?: return
        val scene = sceneManager.currentScene ?: return

        val rowHeight = ImGui.getFrameHeightWithSpacing().coerceAtLeast(1f)
        val pageSize = (ImGui.getContentRegionAvailY() / rowHeight).toInt() - 1
        val step = HierarchyKeyNavigation.step(key, lastDrawnRows, scene.selectedGameObject, { it.uId in expandedNodes }, pageSize)
        step.toggle?.let { forcedOpen[it.uId] = step.open }
        step.select?.let {
            eventSystem.publish(GameObjectSelected(it))
            selectionAnchor = it
            scrollToUid = it.uId
        }
    }

    private fun rebuildFlatList(scene: Scene) {
        flatObjectList = buildFlatList(scene)
    }

    private fun buildFlatList(scene: Scene): List<GameObject> {
        val result = mutableListOf<GameObject>()
        scene.persistentChildren.toList().forEach { obj ->
            if (obj.isTopLevel) {
                flattenTreeNode(obj, result)
            }
        }
        return result
    }

    private fun flattenTreeNode(obj: GameObject, result: MutableList<GameObject>) {
        result.add(obj)
        if (expandedNodes.contains(obj.uId) || obj.persistentChildren.isEmpty()) {
            obj.persistentChildren.toList().forEach { child ->
                flattenTreeNode(child, result)
            }
        }
    }

    private fun onRowClicked(obj: GameObject) {
        val scene = sceneManager.currentScene ?: return
        val io = ImGui.getIO()
        val ctrl = io.keyCtrl
        val shift = io.keyShift
        val current = scene.selectedGameObjects
        if (!ctrl && !shift && current.size > 1 && scene.isSelected(obj)) {
            pendingSingleClick = obj
        } else if (!ctrl && !shift) {
            eventSystem.publish(GameObjectSelected(obj))
        } else {
            eventSystem.publish(ViewportAction.MultiSelectionChanged(SelectionLogic.hierarchyClick(current, obj, lastDrawnRows, selectionAnchor, ctrl, shift)))
        }
        selectionAnchor = SelectionLogic.anchorAfter(selectionAnchor, obj, shift)
    }

    private fun canFlattenUnder(scene: Scene, obj: GameObject): Boolean =
        obj.components.none { it is TerrainComponent } &&
            TerrainEditing.terrainsIn(scene).isNotEmpty() &&
            TerrainActionHandler.hasFootprint(obj)

    private fun startRename(go: GameObject) {
        editingObjUid = go.uId
        editNameStr.set(go.name)
        focusEditInput = true
    }

    private fun doTreeNode(obj: GameObject, filter: String) {
        val matchesFilter = filter.isEmpty() || obj.name.contains(filter, ignoreCase = true)
        val hasMatchingChild = hasMatchingChild(obj, filter)

        if (!matchesFilter && !hasMatchingChild) return

        drawnRows += obj
        ImGui.pushID(obj.uId)
        ImGui.tableNextRow()
        ImGui.tableNextColumn()

        var flags = ImGuiTreeNodeFlags.FramePadding or ImGuiTreeNodeFlags.OpenOnArrow or ImGuiTreeNodeFlags.SpanAvailWidth
        if (obj.persistentChildren.isEmpty()) {
            flags = flags or ImGuiTreeNodeFlags.Leaf
        }
        if (sceneManager.currentScene?.isSelected(obj) == true) {
            flags = flags or ImGuiTreeNodeFlags.Selected
        }

        if (filter.isNotEmpty() && hasMatchingChild) {
            ImGui.setNextItemOpen(true, ImGuiCond.Always)
        }

        forcedOpen.remove(obj.uId)?.let { ImGui.setNextItemOpen(it, ImGuiCond.Always) }

        val isEditing = editingObjUid == obj.uId
        val nodeOpen = if (isEditing) {
            val isOpen = ImGui.treeNodeEx("##${obj.uId}", flags)
            ImGui.sameLine()
            ImGui.pushItemWidth(-1f)

            if (focusEditInput) {
                ImGui.setKeyboardFocusHere()
                focusEditInput = false
            }

            val enterPressed = ImGui.inputText(
                "##rename_${obj.uId}",
                editNameStr,
                ImGuiInputTextFlags.EnterReturnsTrue or ImGuiInputTextFlags.AutoSelectAll
            )

            if (enterPressed) {
                val newName = editNameStr.get()
                val oldName = obj.name
                if (newName != oldName) {
                    eventSystem.publish(RenameGameObject(obj, newName))
                }
                editingObjUid = null
            } else if (ImGui.isItemDeactivated()) {
                if (ImGui.isKeyPressed(GLFW_KEY_ESCAPE)) {
                    editingObjUid = null
                } else {
                    val newName = editNameStr.get()
                    val oldName = obj.name
                    if (newName != oldName) {
                        eventSystem.publish(RenameGameObject(obj, newName))
                    }
                    editingObjUid = null
                }
            }

            ImGui.popItemWidth()
            isOpen
        } else {
            val dimmed = hiddenAncestors > 0 || !obj.isVisible
            if (dimmed) ImGui.pushStyleColor(ImGuiCol.Text, ImGui.getColorU32(ImGuiCol.TextDisabled))
            val isOpen = ImGui.treeNodeEx("${HierarchyRowIcon.of(obj)} ${obj.name}###row", flags)
            if (dimmed) ImGui.popStyleColor()
            isOpen
        }
        // Scripts find the row by its entity path: `window.hierarchy/Player/Board`; its buttons and children are in
        // its scope, until the pop at the end.
        if (UiProbe.active) UiProbe.item(null, obj.name, value = if (isSelected(obj)) "selected" else null)
        UiProbe.push(null, obj.name)

        if (scrollToUid == obj.uId) {
            val viewTop = ImGui.getWindowPosY()
            HierarchyKeyNavigation.scrollAlign(ImGui.getItemRectMinY(), ImGui.getItemRectMaxY(), viewTop, viewTop + ImGui.getWindowHeight())
                ?.let { ImGui.setScrollHereY(it) }
            scrollToUid = null
        }

        if (!isEditing) {
            if (ImGui.isItemHovered() && ImGui.isMouseDoubleClicked(0)) {
                startRename(obj)
                eventSystem.publish(GameObjectSelected(obj))
            } else if (ImGui.isItemClicked()) {
                onRowClicked(obj)
            }
            if (pendingSingleClick === obj && ImGui.isMouseReleased(0)) {
                pendingSingleClick = null
                if (ImGui.isItemHovered()) eventSystem.publish(GameObjectSelected(obj))
            }

            if (ImGui.beginDragDropSource()) {
                // Dragging a selected row moves the whole selection (the Reparent handler expands it).
                pendingSingleClick = null
                ImGui.setDragDropPayload("GAMEOBJECT_UID", obj.uId as Any)
                val dragged = SelectionLogic.targets(sceneManager.currentScene, obj)
                if (dragged.size > 1) {
                    ImGui.text(stringManager.getString("ctx.hierarchy.drag_tooltip_many", dragged.size))
                } else {
                    ImGui.text(stringManager.getString("ctx.hierarchy.drag_tooltip", obj.name))
                }
                ImGui.endDragDropSource()
            }

            if (ImGui.beginDragDropTarget()) {
                ImGui.pushStyleColor(ImGuiCol.Separator, ImGui.getColorU32(ImGuiCol.DragDropTarget))
                ImGui.separator()
                ImGui.popStyleColor()
                val payload = ImGui.acceptDragDropPayload<Int>("GAMEOBJECT_UID")
                if (payload != null) {
                    val draggedObject = engine.gameObjectManager.getGameObject(payload)
                    // Cycles and no-op moves are rejected by the Reparent handler (ReparentGameObjectCommand.isValid).
                    if (draggedObject != null && draggedObject !== obj) {
                        eventSystem.publish(Reparent(draggedObject, obj))
                    }
                }
                ImGui.endDragDropTarget()
            }
        }

        // Item menu: create, main actions, clipboard, tree, then the destructive Delete last.
        if (ImGui.beginPopupContextItem(contextPopupId("hierarchy", obj.uId))) {
            if (ImGui.beginMenu(stringManager.label("context.hierarchy.create_empty_child", "${Icons.PLUS} "))) {
                val emptyChild = EditorActions.get(EditorActions.CREATE_EMPTY_CHILD)
                MenuItems.render(stringManager, emptyChild, MenuTarget(sceneManager.currentScene, obj))
                ImGui.endMenu()
            }
            UiCreateMenu.render(stringManager, obj)

            ImGui.separator()

            if (stringManager.tipped(ImGui.menuItem("${Icons.EDIT} ${stringManager.getString("context.hierarchy.rename")}", EditorShortcuts.RENAME.display()), "context.hierarchy.rename", EditorShortcuts.RENAME)) {
                startRename(obj)
            }
            if (stringManager.tipped(ImGui.menuItem("${Icons.CLONE} ${stringManager.getString("context.hierarchy.duplicate")}", EditorShortcuts.DUPLICATE.display()), "context.hierarchy.duplicate", EditorShortcuts.DUPLICATE)) {
                eventSystem.publish(Duplicate(obj))
            }
            // A FLATTEN stamp under the object, on the terrain beneath it
            val scene = sceneManager.currentScene
            if (scene != null && canFlattenUnder(scene, obj) &&
                stringManager.tipped(ImGui.menuItem("${Icons.MAGIC} ${stringManager.getString("context.hierarchy.flatten_terrain_under")}"), "context.hierarchy.flatten_terrain_under")
            ) {
                eventSystem.publish(TerrainAction.FlattenUnder(obj))
            }
            if (stringManager.tipped(ImGui.menuItem("${Icons.EYE} ${stringManager.getString("context.hierarchy.focus_in_viewport")}", EditorShortcuts.FOCUS.display()), "context.hierarchy.focus_in_viewport", EditorShortcuts.FOCUS)) {
                eventSystem.publish(GameObjectSelected(obj))
                EditorActions.runIfEnabled("viewport.focus_selected")
            }
            val lockKey = if (obj.isLocked) "context.hierarchy.unlock" else "context.hierarchy.lock"
            val lockLabel = "${if (obj.isLocked) Icons.UNLOCK else Icons.LOCK} ${stringManager.getString(lockKey)}"
            if (stringManager.tipped(ImGui.menuItem(lockLabel, EditorShortcuts.TOGGLE_LOCK.display()), lockKey, EditorShortcuts.TOGGLE_LOCK)) {
                eventSystem.publish(ToggleLock(obj, !obj.isLocked))
            }
            val visKey = if (obj.isVisible) "context.hierarchy.hide" else "context.hierarchy.show"
            val visLabel = "${if (obj.isVisible) Icons.EYE_SLASH else Icons.EYE} ${stringManager.getString(visKey)}"
            if (stringManager.tipped(ImGui.menuItem(visLabel, EditorShortcuts.TOGGLE_VISIBILITY.display()), visKey, EditorShortcuts.TOGGLE_VISIBILITY)) {
                eventSystem.publish(ToggleVisibility(obj, !obj.isVisible))
            }

            ImGui.separator()

            if (stringManager.tipped(ImGui.menuItem("${Icons.COPY} ${stringManager.getString("context.hierarchy.copy")}", EditorShortcuts.COPY.display()), "context.hierarchy.copy", EditorShortcuts.COPY)) {
                eventSystem.publish(ViewportAction.CopyClipboard(obj))
            }
            if (stringManager.tipped(ImGui.menuItem("${Icons.CUT} ${stringManager.getString("context.hierarchy.cut")}", EditorShortcuts.CUT.display()), "context.hierarchy.cut", EditorShortcuts.CUT)) {
                eventSystem.publish(ViewportAction.CutClipboard(obj))
            }
            if (stringManager.tipped(ImGui.menuItem("${Icons.PASTE} ${stringManager.getString("context.hierarchy.paste_as_child")}"), "context.hierarchy.paste_as_child")) {
                eventSystem.publish(PasteClipboard(obj))
            }

            ImGui.separator()

            if (stringManager.tipped(ImGui.menuItem("${Icons.EXPAND} ${stringManager.getString("context.hierarchy.expand_all")}"), "context.hierarchy.expand_all")) {
                sceneManager.currentScene?.let { expandAll(it) }
            }
            if (stringManager.tipped(ImGui.menuItem("${Icons.ARROW_UP} ${stringManager.getString("context.hierarchy.collapse_all")}"), "context.hierarchy.collapse_all")) {
                collapseAll(sceneManager.currentScene)
            }

            ImGui.separator()

            if (stringManager.tipped(ImGui.menuItem("${Icons.TRASH} ${stringManager.getString("context.hierarchy.delete")}", EditorShortcuts.DELETE.display()), "context.hierarchy.delete", EditorShortcuts.DELETE)) {
                sceneManager.currentScene?.let { scn ->
                    eventSystem.publish(Delete(obj, scn))
                }
            }
            ImGui.endPopup()
        }

        ImGui.tableNextColumn()

        val visIcon = if (obj.isVisible) Icons.EYE else Icons.EYE_SLASH
        val visColor = if (obj.isVisible) ImGui.getColorU32(ImGuiCol.Text) else ImGui.getColorU32(ImGuiCol.TextDisabled)
        ImGui.pushStyleColor(ImGuiCol.Text, visColor)

        ImGui.pushStyleColor(ImGuiCol.Button, 0)
        ImGui.pushStyleColor(ImGuiCol.ButtonHovered, ImGui.getColorU32(ImGuiCol.FrameBgHovered))
        ImGui.pushStyleColor(ImGuiCol.ButtonActive, ImGui.getColorU32(ImGuiCol.FrameBgActive))

        if (ImGui.button("$visIcon##vis_${obj.uId}")) {
            val newVis = !obj.isVisible
            eventSystem.publish(ToggleVisibility(obj, newVis))
        }
        UiProbe.item("tbl.hierarchy.visibility", value = if (obj.isVisible) "on" else "off")
        Tooltips.text(
            stringManager.getString(
                if (obj.isVisible) "tooltip.hierarchy.hide" else "tooltip.hierarchy.show",
                EditorShortcuts.TOGGLE_VISIBILITY.display()
            )
        )
        ImGui.popStyleColor(4)

        ImGui.tableNextColumn()

        val lockIcon = if (obj.isLocked) Icons.LOCK else Icons.UNLOCK
        val lockColor = if (obj.isLocked) ImGui.getColorU32(ImGuiCol.Text) else ImGui.getColorU32(ImGuiCol.TextDisabled)
        ImGui.pushStyleColor(ImGuiCol.Text, lockColor)
        ImGui.pushStyleColor(ImGuiCol.Button, 0)
        ImGui.pushStyleColor(ImGuiCol.ButtonHovered, ImGui.getColorU32(ImGuiCol.FrameBgHovered))
        ImGui.pushStyleColor(ImGuiCol.ButtonActive, ImGui.getColorU32(ImGuiCol.FrameBgActive))

        if (ImGui.button("$lockIcon##lock_${obj.uId}")) {
            val newLock = !obj.isLocked
            eventSystem.publish(ToggleLock(obj, newLock))
        }
        UiProbe.item("tbl.hierarchy.lock", value = if (obj.isLocked) "on" else "off")
        Tooltips.text(
            stringManager.getString(
                if (obj.isLocked) "tooltip.hierarchy.unlock" else "tooltip.hierarchy.lock",
                EditorShortcuts.TOGGLE_LOCK.display()
            )
        )
        ImGui.popStyleColor(4)

        if (nodeOpen) {
            expandedNodes.add(obj.uId)
            if (!obj.isVisible) hiddenAncestors++
            obj.persistentChildren.toList().forEach { child ->
                doTreeNode(child, filter)
            }
            if (!obj.isVisible) hiddenAncestors--
            ImGui.treePop()
        } else if (!isEditing) {
            expandedNodes.remove(obj.uId)
        }

        UiProbe.pop()
        ImGui.popID()
    }

    private fun isSelected(obj: GameObject): Boolean = sceneManager.currentScene?.isSelected(obj) == true

    private fun hasMatchingChild(obj: GameObject, filter: String): Boolean {
        if (filter.isEmpty()) return true
        for (child in obj.persistentChildren) {
            if (child.name.contains(filter, ignoreCase = true)) return true
            if (hasMatchingChild(child, filter)) return true
        }
        return false
    }

    internal fun revealSelected(scene: Scene): Boolean {
        val target = scene.selectedGameObject
        val ancestors = HierarchyReveal.ancestorsToOpen(scene, target) ?: return false
        target!!
        if (HierarchyReveal.hiddenByFilter(target, searchQuery.get())) searchQuery.set("")
        ancestors.forEach {
            forcedOpen[it.uId] = true
            expandedNodes.add(it.uId)
        }
        rebuildFlatList(scene)
        scrollToUid = target.uId
        return true
    }

    private fun expandAll(scene: Scene) {
        scene.persistentChildren.toList().forEach { obj ->
            if (obj.persistentChildren.isNotEmpty()) {
                expandedNodes.add(obj.uId)
            }
        }
        rebuildFlatList(scene)
    }

    private fun collapseAll(scene: Scene?) {
        scene ?: return
        expandedNodes.clear()
        rebuildFlatList(scene)
    }

    private fun startSceneRename(scene: Scene) {
        editingObjUid = SPECIAL_UID_SCENE_RENAME
        editNameStr.set(scene.name)
        focusEditInput = true
    }

    private fun finishSceneRename(scene: Scene) {
        val newName = editNameStr.get().trim()
        if (newName.isNotBlank() && newName != scene.name) {
            eventSystem.publish(SceneAction.RenameRequested(scene, newName))
        }
        editingObjUid = null
    }
}
