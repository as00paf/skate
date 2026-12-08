package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.events.ViewportAction.AddComponent
import com.pafoid.skate.editor.events.ViewportAction.RemoveComponent
import com.pafoid.skate.editor.events.ViewportAction.RenameComponent
import com.pafoid.skate.editor.events.ViewportAction.RenameGameObject
import com.pafoid.skate.editor.events.ViewportAction.SetComponentEnabled
import com.pafoid.skate.editor.events.ViewportAction.SetGameObjectEnabled
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EditorModal
import com.pafoid.skate.editor.imgui.FooterButton
import com.pafoid.skate.editor.imgui.ImGuiIds
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.components.MultiEdit
import com.pafoid.skate.editor.imgui.components.imgui
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.editor.systems.ComponentClipboard
import imgui.ImGui
import imgui.flag.ImGuiInputTextFlags
import imgui.flag.ImGuiPopupFlags
import imgui.type.ImBoolean
import imgui.type.ImString
import com.pafoid.skate.editor.ui.windows.assets.FileInspector
import com.pafoid.skate.editor.ui.windows.assets.InspectedFile

class PropertiesWindow(
    private val engine: Engine,
    private val hasProject: () -> Boolean = { true },
    /** Import settings of project files selected in the Project window (EDT-66). */
    private val fileInspectors: List<FileInspector> = emptyList(),
) : EditorWindow("window.properties", true) {
    private val stringManager = engine.stringManager
    private val eventSystem = engine.eventSystem
    private val sceneManager = engine.sceneManager

    private val searchString = ImString(128)

    private val removal = ComponentRemovalConfirmation()
    private val removalModal = RemoveComponentModal()

    /** Set by the empty-space menu; the Add Component popup opens in the window's own ID scope. */
    private var openAddComponent = false

    /** A drawn Add Component row: its shown [name] and rectangle (min x, min y, max x, max y). */
    internal class MenuRow(val name: String, val rect: FloatArray)

    /** Last drawn Add Component rows by component class, and the add button, for tests. */
    internal val lastAddMenu = LinkedHashMap<String, MenuRow>()
    internal var lastAddButton: FloatArray? = null

    /** Copy / paste of component values (EDT-110); a paste loads the copy's assets as opening a scene does. */
    internal val clipboard = ComponentClipboard({ engine.serializer.json }) { holder ->
        if (holder is Scene) {
            holder.getComponent<EnvironmentComponent>()?.let { env ->
                env.skyTexture?.filePath?.let { env.skyTexture = engine.assetsManager.getTexture(it) }
            }
        } else {
            engine.sceneManager.resolveReferences(holder)
        }
    }
    /** The Add Component menu's group items last drawn (EDT-109), by translated group name, for the UI test. */
    internal val lastAddGroups = LinkedHashMap<String, MenuRow>()

    private fun itemRect() = floatArrayOf(ImGui.getItemRectMinX(), ImGui.getItemRectMinY(), ImGui.getItemRectMaxX(), ImGui.getItemRectMaxY())

    override val icon: String = Icons.SLIDERS
    override val relatedWindows = listOf("window.hierarchy", "window.game_viewport", "window.project")

    private val inspectedFile = InspectedFile()

    init {
        eventSystem.subscribe<FileSystemEvent.FileSelected> { event ->
            val file = java.io.File(event.path)
            if (fileInspectors.any { it.handles(file) }) inspectedFile.select(file, sceneManager.currentScene?.selectedGameObject)
            else inspectedFile.clear()
        }
    }

    override fun imgui() {
        val go = sceneManager.currentScene?.selectedGameObject ?: sceneManager.currentScene

        beginWindow(stringManager)
        header(stringManager)
        val file = inspectedFile.current(sceneManager.currentScene?.selectedGameObject)
        val inspector = file?.let { f -> fileInspectors.firstOrNull { it.handles(f) } }
        if (file != null && inspector != null) {
            inspector.render(file)
            ImGui.end()
            return
        }
        val selection = sceneManager.currentScene?.selectedGameObjects.orEmpty()
        if (selection.size > 1) {
            multiSelection(selection)
            ImGui.end()
            return
        }
        MultiEdit.clear()
        when {
            go != null -> {}
            hasProject() -> EmptyState.noScene(stringManager)
            else -> EmptyState.noProject(stringManager, eventSystem)
        }
        go?.let { go ->
            if (go !is Scene) {
                enabledCheckbox(go)
                ImGui.spacing()
            }
            objectName(go)
            // No selection: the inspector shows the scene itself; say so (EDT-10).
            if (go is Scene) MImGui.textDisabled("${Icons.INFO} ${stringManager.getString("empty.no_selection")}")
            ImGui.spacing()
            ImGui.separator()
            ImGui.spacing()
            searchBar()
            ImGui.spacing()
            ImGui.separator()
            ImGui.spacing()

            val components = go.components.filter {
                it.name.contains(
                    searchString.get(),
                    true
                ) || it.javaClass.simpleName.contains(searchString.get())
            }
            components.sortedBy { it.javaClass.simpleName }.forEach { component ->
                renderComponentWithContextMenu(go, component)
            }

            emptySpaceMenu(go)
            contextualMenu(go)
        }
        removeComponentModal(go)

        ImGui.spacing()
        ImGui.end()
    }

    /**
     * EDT-74: several objects selected. Only the components every one of them has are shown, drawn from the primary
     * object; an edit is copied to the same component of every selected object ([MultiEdit]), as one undo step.
     */
    private fun multiSelection(selection: List<GameObject>) {
        MultiEdit.inspect(selection)
        ImGui.text(stringManager.getString("properties.multi.count", selection.size))
        MImGui.textDisabled("${Icons.INFO} ${stringManager.getString("properties.multi.hint")}")
        ImGui.spacing()
        ImGui.separator()
        ImGui.spacing()
        val shared = MultiEdit.shared(selection)
        if (shared.isEmpty()) {
            EmptyState.nothingYet(stringManager, Icons.SLIDERS, "properties.multi.none")
            return
        }
        shared.forEach { component ->
            if (ImGui.collapsingHeader(component.name)) {
                component.imgui(engine)
                ImGui.spacing()
            }
        }
    }

    private fun renderComponentWithContextMenu(go: GameObject, component: Component) {
        val headerLabel = component.name
        
        if (ImGui.collapsingHeader(headerLabel)) {
            enabledCheckbox(component)
            ImGui.spacing()
            componentName(component)
            ImGui.spacing()
            ImGui.separator()
            ImGui.spacing()
            component.imgui(engine)
            ImGui.spacing()
            ImGui.separator()
            ImGui.spacing()
        }

        // Component menu (EDT-51 §2.3): main actions, then the destructive Remove last, behind the same confirmation
        // as the trash button. Copy / Paste Component Values (EDT-110): one undo step, through the inspector's edits.
        if (ImGui.beginPopupContextItem("${component.javaClass.simpleName}_context")) {
            if (stringManager.tipped(ImGui.menuItem("${Icons.ARROW_ROTATE} ${stringManager.getString("context.properties.reset_to_default")}"), "context.properties.reset_to_default")) {
                eventSystem.publish(ComponentFieldAction.Reset(component))
            }
            if (stringManager.tipped(ImGui.menuItem("${Icons.COPY} ${stringManager.getString("context.properties.copy_component")}"), "context.properties.copy_component")) {
                if (!clipboard.copy(component)) engine.logger.logEditor("Could not copy ${component.javaClass.simpleName}: it cannot be saved", LogLevel.WARN)
            }
            val pasteValues = ImGui.menuItem("${Icons.PASTE} ${stringManager.getString("context.properties.paste_component_values")}", null, false, clipboard.canPasteValues(component))
            if (stringManager.tipped(pasteValues, "context.properties.paste_component_values")) {
                clipboard.valueChanges(component)?.takeIf { it.isNotEmpty() }?.let { eventSystem.publish(ComponentFieldAction.Edited(component, it)) }
            }
            ImGui.separator()
            if (stringManager.tipped(ImGui.menuItem("${Icons.TRASH} ${stringManager.getString("context.properties.remove_component")}"), "context.properties.remove_component")) {
                removal.request(component)
            }
            ImGui.endPopup()
        }
    }
    
    private fun enabledCheckbox(go: GameObject) {
        val isEnabled = ImBoolean(go.isEnabled)
        if (ImGui.checkbox("##enabled_checkbox" + go.uId, isEnabled)) {
            eventSystem.publish(SetGameObjectEnabled(go, isEnabled.get()))
        }

        ImGui.sameLine()
        ImGui.text(stringManager.getString("lbl.systems.enabled"))
    }

    private fun objectName(go: GameObject) {
        ImGui.text(stringManager.getString("lbl.name"))
        ImGui.sameLine()
        ImGui.pushItemWidth(ImGui.getContentRegionAvailX())

        val name = ImString(go.name, 128)
        val flags = ImGuiInputTextFlags.EnterReturnsTrue or ImGuiInputTextFlags.AutoSelectAll
        if (ImGui.inputText("##name_input" + go.uId, name, flags)) {
            eventSystem.publish(RenameGameObject(go, name.get()))
        }
        ImGui.popItemWidth()
    }

    private fun searchBar() {
        ImGui.text(stringManager.getString("lbl.components"))
        ImGui.spacing()

        // Search bar
        val buttonSize = ImGui.getFrameHeight()
        val spacing = ImGui.getStyle().itemSpacingX
        ImGui.pushItemWidth(ImGui.getContentRegionAvailX() - buttonSize - spacing)
        val flags = ImGuiInputTextFlags.AutoSelectAll
        ImGui.inputTextWithHint("##search_input","${Icons.SEARCH} ${stringManager.getString("lbl.search")}...", searchString, flags)
        ImGui.popItemWidth()
        ImGui.sameLine()
        if(ImGui.button(Icons.PLUS, buttonSize, buttonSize)) {
            ImGui.openPopup("add_component_popup")
        }
        Tooltips.text(stringManager.getString("tooltip.properties.add_component"))
        lastAddButton = itemRect()
    }

    /** Right-click on empty space (EDT-51 §2.3): add a component. */
    private fun emptySpaceMenu(go: GameObject) {
        if (ImGui.beginPopupContextWindow("##properties_empty_space", ImGuiPopupFlags.MouseButtonRight or ImGuiPopupFlags.NoOpenOverItems)) {
            if (stringManager.tipped(ImGui.menuItem("${Icons.PLUS} ${stringManager.getString("context.properties.add_component")}"), "context.properties.add_component")) {
                openAddComponent = true
            }
            // EDT-110: the copied component as a new one (when the object has none of that class), undoable.
            val pasteNew = ImGui.menuItem("${Icons.PASTE} ${stringManager.getString("context.properties.paste_component_new")}", null, false, clipboard.canPasteAsNew(go))
            if (stringManager.tipped(pasteNew, "context.properties.paste_component_new")) {
                clipboard.instance()?.let { pasted -> eventSystem.publish(AddComponent(go, { pasted })) }
            }
            ImGui.endPopup()
        }
        if (openAddComponent) {
            openAddComponent = false
            ImGui.openPopup("add_component_popup")
        }
    }

    private fun contextualMenu(go: GameObject) {
        if (ImGui.beginPopup("add_component_popup")) {
            lastAddMenu.clear()
            lastAddGroups.clear()
            // EDT-124: engine components and the game's registered ones, by translated name. EDT-109: by group, one
            // submenu each (the whole list is taller than the screen); a search shows every match under its group.
            val filter = searchString.get()
            val groups = AddableComponents.grouped(go, filter, stringManager::getString)
            if (groups.isEmpty()) MImGui.textDisabled(stringManager.getString("lbl.properties.add_component.none"))
            groups.forEach { (category, rows) ->
                if (filter.isBlank()) {
                    val open = ImGui.beginMenu("$category##add_group_${rows.first().first.category.id}")
                    lastAddGroups[category] = MenuRow(category, itemRect())
                    if (open) {
                        addComponentRows(go, rows)
                        ImGui.endMenu()
                    }
                } else {
                    MImGui.labeledSeparator(category)
                    addComponentRows(go, rows)
                }
            }
            ImGui.endPopup()
        }
    }

    private fun addComponentRows(go: GameObject, rows: List<Pair<AddableComponent, String>>) {
        rows.forEach { (entry, name) ->
            val clicked = ImGui.menuItem("$name##add_${entry.type.java.simpleName}")
            Tooltips.always(entry.type.java.simpleName)
            lastAddMenu[entry.type.java.simpleName] = MenuRow(name, itemRect())
            if (clicked) {
                eventSystem.publish(AddComponent(go, entry.create))
                ImGui.closeCurrentPopup()
            }
        }
    }

    fun enabledCheckbox(cmp: Component) {
        val isEnabled = ImBoolean(cmp.enabled)
        if (ImGui.checkbox("##cmp_enabled_checkbox" + cmp.uId, isEnabled)) {
            eventSystem.publish(SetComponentEnabled(cmp, isEnabled.get()))
        }

        ImGui.sameLine()
        ImGui.text(stringManager.getString("lbl.systems.enabled"))
        ImGui.sameLine()
        val buttonSize = ImGui.getFrameHeight()
        if (stringManager.tippedWith(ImGui.button(Icons.TRASH, buttonSize, buttonSize), "tooltip.properties.remove_component")) {
            removal.request(cmp)
        }
    }

    /**
     * The one Remove-component confirmation (EDT-49), on the standard modal (EDT-52B). It used to be submitted inside
     * every expanded component with a shared ID, so it was drawn once per component (duplicated content) and could
     * confirm the wrong component. [ComponentRemovalConfirmation] keeps the request; the modal only shows it.
     */
    private fun removeComponentModal(inspected: GameObject?) {
        if (removal.consumeOpenRequest()) removalModal.open()
        removalModal.inspected = inspected
        removalModal.render()
        removal.sync(inspected, ImGui.isPopupOpen(ImGuiIds.stable("", REMOVE_TITLE_KEY)))
    }

    private inner class RemoveComponentModal : EditorModal(stringManager, Icons.TRASH) {
        var inspected: GameObject? = null

        override val titleKey = REMOVE_TITLE_KEY

        override fun content() {
            val target = removal.pending
            val on = inspected
            if (target == null || on == null) {
                // The request was dropped (undo, selection change): nothing left to confirm.
                ImGui.closeCurrentPopup()
                return
            }
            ImGui.pushTextWrapPos(ImGui.getFontSize() * 28f)
            ImGui.textWrapped(stringManager.getString("lbl.hierarchy.remove_component_named", target.name, on.name))
            ImGui.popTextWrapPos()
        }

        override fun buttons() = listOf(
            FooterButton("btn.cancel", FooterButton.Role.CANCEL) { removal.cancel() },
            FooterButton("context.properties.remove_component", FooterButton.Role.DANGER) {
                removal.confirm(inspected)?.let { eventSystem.publish(RemoveComponent(it)) }
            },
        )
    }

    private companion object {
        const val REMOVE_TITLE_KEY = "lbl.hierarchy.remove_component_title"
    }

    fun componentName(cmp: Component) {
        ImGui.text(stringManager.getString("lbl.name"))
        ImGui.sameLine()
        ImGui.pushItemWidth(ImGui.getContentRegionAvailX())

        val name = ImString(cmp.name, 128)
        val flags = ImGuiInputTextFlags.EnterReturnsTrue or ImGuiInputTextFlags.AutoSelectAll
        if (ImGui.inputText("##name_input" + cmp.uId, name, flags)) {
            eventSystem.publish(RenameComponent(cmp, name.get()))
        }

        ImGui.spacing()
        ImGui.text("${stringManager.getString("lbl.type")}: ${cmp.javaClass.simpleName}")
        ImGui.spacing()

        ImGui.popItemWidth()
    }
}
