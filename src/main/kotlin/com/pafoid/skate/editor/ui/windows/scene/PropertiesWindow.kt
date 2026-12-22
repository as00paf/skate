package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.events.ViewportAction.AddComponent
import com.pafoid.skate.editor.events.ViewportAction.RemoveComponent
import com.pafoid.skate.editor.events.ViewportAction.RenameGameObject
import com.pafoid.skate.editor.events.ViewportAction.SetComponentEnabled
import com.pafoid.skate.editor.events.ViewportAction.SetGameObjectEnabled
import com.pafoid.skate.editor.imgui.EditorModal
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.FooterButton
import com.pafoid.skate.editor.imgui.ImGuiIds
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.PlayModeIndicator
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.components.MultiEdit
import com.pafoid.skate.editor.imgui.components.imgui
import com.pafoid.skate.editor.imgui.components.wrappedHint
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.systems.ComponentClipboard
import com.pafoid.skate.editor.ui.windows.assets.FileInspector
import com.pafoid.skate.editor.ui.windows.assets.InspectedFile
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import imgui.ImGui
import imgui.flag.ImGuiInputTextFlags
import imgui.flag.ImGuiPopupFlags
import imgui.type.ImBoolean
import imgui.type.ImString
import java.io.File

class PropertiesWindow(
    private val engine: Engine,
    private val hasProject: () -> Boolean = { true },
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

    internal class MenuRow(val name: String, val rect: FloatArray)

    internal val lastAddMenu = LinkedHashMap<String, MenuRow>()
    internal var lastAddButton: FloatArray? = null

    /** Copy / paste of component values; a paste loads the copy's assets as opening a scene does. */
    internal val clipboard = ComponentClipboard({ engine.serializer.json }) { holder ->
        if (holder is Scene) {
            holder.getComponent<EnvironmentComponent>()?.let { env ->
                env.skyTexture?.filePath?.let { env.skyTexture = engine.assetsManager.getTexture(it) }
            }
        } else {
            engine.sceneManager.resolveReferences(holder)
        }
    }
    internal val lastAddGroups = LinkedHashMap<String, MenuRow>()

    private fun itemRect() = floatArrayOf(ImGui.getItemRectMinX(), ImGui.getItemRectMinY(), ImGui.getItemRectMaxX(), ImGui.getItemRectMaxY())

    override val icon: String = Icons.SLIDERS
    override val relatedWindows = listOf("window.hierarchy", "window.game_viewport", "window.project")

    private val inspectedFile = InspectedFile()

    init {
        eventSystem.subscribe<FileSystemEvent.FileSelected> { event ->
            val file = File(event.path)
            if (fileInspectors.any { it.handles(file) }) {
                inspectedFile.select(file, sceneManager.currentScene?.selectedGameObject)
            } else {
                inspectedFile.clear()
            }
        }
    }

    override fun imgui() {
        val go = sceneManager.currentScene?.selectedGameObject ?: sceneManager.currentScene

        beginWindow(stringManager)
        header(stringManager)
        PlayModeIndicator.banner(stringManager, PlayModeIndicator.mode(engine), this)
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
            // No selection: the inspector shows the scene itself; say so.
            if (go is Scene) wrappedHint("${Icons.INFO} ${stringManager.getString("empty.no_selection")}")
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
            InspectorComponentOrder.sorted(components, ::headerTitle).forEach { component ->
                renderComponentWithContextMenu(component)
            }

            emptySpaceMenu(go)
            contextualMenu(go)
        }
        removeComponentModal(go)

        ImGui.spacing()
        ImGui.end()
    }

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
            val open = componentHeader(component)
            if (open) {
                UiProbe.scope(component.javaClass.simpleName, component.name) { component.imgui(engine) }
                ImGui.spacing()
            }
        }
    }

    /**
     * A component's header, reported to the UI probe by its class (`Transform`), with `open` or `closed` as its value;
     * the fields under it are reported in its scope: `window.properties/Transform/translation/X`.
     */
    private fun headerTitle(component: Component): String {
        val key = ComponentRegistry.nameKey(component::class)
        return if (stringManager.hasString(key)) stringManager.getString(key) else component.name
    }

    private fun componentHeader(component: Component, controls: Boolean = false): Boolean {
        val type = component.javaClass.simpleName
        val removable = controls && component !is Transform
        if (removable) {
            val isEnabled = ImBoolean(component.enabled)
            val toggled = UiProbe.scope(type, component.name) {
                val checkbox = ImGui.checkbox("##cmp_enabled_$type${component.uId}", isEnabled)
                stringManager.tippedWith(checkbox, "tooltip.properties.component_enabled")
            }
            if (toggled) eventSystem.publish(SetComponentEnabled(component, isEnabled.get()))
            ImGui.sameLine()
        }
        val title = headerTitle(component)
        val label = "$title###hdr_$type"
        val visible = ImBoolean(true)
        val open = if (removable) ImGui.collapsingHeader(label, visible) else ImGui.collapsingHeader(label)
        if (removable && !visible.get()) removal.request(component)
        UiProbe.item(type, title, value = if (open) "open" else "closed")
        return open
    }

    private fun renderComponentWithContextMenu(component: Component) {
        val open = componentHeader(component, controls = true)
        componentMenu(component)
        UiProbe.scope(component.javaClass.simpleName, component.name) { componentBody(component, open) }
    }

    private fun componentBody(component: Component, open: Boolean) {
        if (open) {
            component.imgui(engine)
            ImGui.spacing()
            ImGui.separator()
            ImGui.spacing()
        }
    }

    // Right after the header, so the right-click that opens it is the header's (the popup attaches to the last item).
    // Component menu: main actions, then the destructive Remove last, behind the same confirmation as the trash
    // button. Copy / Paste Component Values: one undo step, through the inspector's edits.
    private fun componentMenu(component: Component) {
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
        UiProbe.item("lbl.name", stringManager.getString("lbl.name"), value = go.name)
        ImGui.popItemWidth()
    }

    private fun searchBar() {
        ImGui.text(stringManager.getString("lbl.components"))
        ImGui.spacing()

        val buttonSize = ImGui.getFrameHeight()
        val spacing = ImGui.getStyle().itemSpacingX
        ImGui.pushItemWidth(ImGui.getContentRegionAvailX() - buttonSize - spacing)
        val flags = ImGuiInputTextFlags.AutoSelectAll
        ImGui.inputTextWithHint("##search_input", "${Icons.SEARCH} ${stringManager.getString("lbl.search")}...", searchString, flags)
        UiProbe.item("lbl.search", stringManager.getString("lbl.search"), value = searchString.get())
        ImGui.popItemWidth()
        ImGui.sameLine()
        if (stringManager.tippedWith(ImGui.button(Icons.PLUS, buttonSize, buttonSize), "tooltip.properties.add_component")) {
            ImGui.openPopup("add_component_popup")
        }
        lastAddButton = itemRect()
    }

    private fun emptySpaceMenu(go: GameObject) {
        if (ImGui.beginPopupContextWindow("##properties_empty_space", ImGuiPopupFlags.MouseButtonRight or ImGuiPopupFlags.NoOpenOverItems)) {
            if (stringManager.tipped(ImGui.menuItem("${Icons.PLUS} ${stringManager.getString("context.properties.add_component")}"), "context.properties.add_component")) {
                openAddComponent = true
            }
            // The copied component as a new one (when the object has none of that class), undoable.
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
            // Engine components and the game's registered ones, by translated name; by group, one submenu each
            // (the whole list is taller than the screen); a search shows every match under its group.
            val filter = searchString.get()
            val groups = AddableComponents.grouped(go, filter, stringManager::getString)
            if (groups.isEmpty()) MImGui.textDisabled(stringManager.getString("lbl.properties.add_component.none"))
            groups.forEach { (category, rows) ->
                if (filter.isBlank()) {
                    val open = ImGui.beginMenu("$category##add_group_${rows.first().first.category.id}")
                    lastAddGroups[category] = MenuRow(category, itemRect())
                    UiProbe.popupItem(category, rows.first().first.category.id)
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
            UiProbe.popupItem(name, entry.type.java.simpleName)
            if (clicked) {
                eventSystem.publish(AddComponent(go, entry.create))
                ImGui.closeCurrentPopup()
            }
        }
    }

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
}
