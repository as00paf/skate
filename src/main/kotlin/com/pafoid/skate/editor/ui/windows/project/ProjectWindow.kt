package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.WindowHeader
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.events.PrefabAction
import com.pafoid.skate.editor.events.ScriptEditorAction
import com.pafoid.skate.editor.events.WindowAction
import com.pafoid.skate.editor.scripting.ScriptTemplates
import com.pafoid.skate.editor.ui.handlers.ScriptEditorActionHandler
import com.pafoid.skate.editor.data.FileSystemItem
import com.pafoid.skate.editor.animation.clipeditor.OpenAnimationClip
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.events.ProjectEvent.CreateFileRequested
import com.pafoid.skate.editor.events.ProjectEvent.DeleteFileRequested
import com.pafoid.skate.editor.events.ProjectEvent.MoveFileRequested
import com.pafoid.skate.editor.events.ProjectEvent.RenameFileRequested
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.ui.windows.assetBrowser.BrowserEmptyState
import com.pafoid.skate.editor.ui.windows.assetBrowser.EmptySpaceItem
import com.pafoid.skate.editor.ui.windows.assetBrowser.EmptySpaceMenu
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.systems.FileSystemScanner
import com.pafoid.skate.editor.systems.FileTypeResolver
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.events.SceneAction
import imgui.flag.ImGuiSelectableFlags
import imgui.internal.ImGui
import imgui.internal.ImGui.beginDragDropSource
import imgui.internal.ImGui.end
import imgui.internal.ImGui.endDragDropSource
import imgui.internal.ImGui.endPopup
import imgui.internal.ImGui.getIO
import imgui.internal.ImGui.inputText
import imgui.internal.ImGui.inputTextWithHint
import imgui.internal.ImGui.isItemClicked
import imgui.internal.ImGui.isKeyPressed
import imgui.internal.ImGui.menuItem
import imgui.internal.ImGui.popID
import imgui.internal.ImGui.popItemWidth
import imgui.internal.ImGui.pushID
import imgui.internal.ImGui.pushItemWidth
import imgui.internal.ImGui.sameLine
import imgui.internal.ImGui.selectable
import imgui.internal.ImGui.separator
import imgui.internal.ImGui.setDragDropPayload
import imgui.internal.ImGui.text
import imgui.internal.ImGui.textColored
import imgui.internal.ImGui.treeNodeEx
import imgui.internal.ImGui.treePop
import imgui.type.ImString
import org.lwjgl.glfw.GLFW
import java.awt.Desktop
import java.awt.Toolkit
import imgui.flag.ImGuiWindowFlags
import java.awt.datatransfer.StringSelection
import java.io.File
import java.io.IOException

class ProjectWindow(
    engine: Engine,
    private val projectManager: ProjectManager,
) : EditorWindow("window.project", true) {
    private val eventSystem = engine.eventSystem
    private val stringManager = engine.stringManager
    private val logger = engine.logger

    private val fileSystemScanner = FileSystemScanner(projectManager, logger, engine.serializer)
    private val searchText = ImString("", 256)
    private var treeCache: List<FileSystemItem> = emptyList()
    private var needsRefresh = true

    // Last filesystem operation error — cleared when a successful operation completes
    private var lastOperationError: String? = null

    init {
        eventSystem.subscribe<FileSystemEvent.FileSystemOperationFailed> { event ->
            lastOperationError = stringManager.getString("lbl.project.filesystem_error", event.operation, event.reason)
        }
        eventSystem.subscribe<FileSystemEvent.FileSystemChangedEvent> {
            lastOperationError = null
        }
        // Search Anywhere and other tools reveal a file here (EDT-61); rescan in case it is new.
        eventSystem.subscribe<FileSystemEvent.RevealInProject> { event ->
            reveal.request(event.path)
            needsRefresh = true
        }
    }

    // Cached status bar counts — only recalculate when treeCache changes
    private var statusFileCount = 0
    private var statusFolderCount = 0
    private var statusTotalSize = 0L
    private var statusTreeVersion = 0

    // Rename state
    private var renamingItemPath: String? = null
    private val renameInput = ImString("", 128)
    private var renameFinished = false

    private val reveal = ProjectReveal()

    /** EDT-142: Reduce mesh on model files; written copies show up after a rescan. */
    private val reduceMesh = ReduceMeshModal(stringManager, StepExecutor.Jobs(engine.jobSystem)) { files ->
        needsRefresh = true
        files.forEach { logger.logEditor("Wrote ${it.path}") }
    }

    // Expanded state: absolute path -> isExpanded
    private val expandedPaths = mutableSetOf<String>()

    // Context menu target
    private var contextTargetItem: FileSystemItem? = null

    // Inline create state
    private var creatingInPath: String? = null
    private var creatingIsDir = false
    private val createInput = ImString("", 128)

    override val icon: String = Icons.FOLDER

    override val relatedWindows: List<String> = listOf("window.asset_browser", "window.hierarchy")

    /** The tree's horizontal scroll and its maximum after the last frame (EDT-129, tests). */
    internal var treeScrollXLastFrame = 0f to 0f
        private set

    /** Set when an item is right-clicked; the item menu opens after the tree, outside the items' ID scopes. */
    private var openItemMenu = false

    override fun imgui() {
        if (!isOpen.get()) return

        // Before begin: a docked tab hidden behind another one has to be brought to the front to draw at all.
        if (reveal.wantsFocus) {
            ImGui.setNextWindowFocus()
            reveal.focusTaken()
        }
        if (beginWindow(stringManager)) {
            if (needsRefresh) {
                treeCache = fileSystemScanner.scanProject()
                needsRefresh = false
                statusTreeVersion++  // Invalidate status cache
            }

            header(stringManager, if (projectManager.hasProject()) ({ renderHeaderTools() }) else null)

            lastOperationError?.let { errorMsg ->
                MImGui.errorText("${Icons.WINDOW_CLOSE} $errorMsg")
                separator()
            }

            if (reveal.filterHidesTarget(searchText.get())) searchText.set("")

            if (!projectManager.hasProject()) {
                EmptyState.noProject(stringManager, eventSystem)
            } else {
                // The tree fills the window above the status bar; its empty space has the create menu (EDT-51 §2.3).
                // EDT-129: it scrolls sideways too, so names deep in the folder tree are never cut off at a narrow dock.
                if (ImGui.beginChild("##project_tree", 0f, -ImGui.getFrameHeightWithSpacing(), false, ImGuiWindowFlags.HorizontalScrollbar)) {
                    renderTree()
                    treeScrollXLastFrame = ImGui.getScrollX() to ImGui.getScrollMaxX()
                    if (openItemMenu) {
                        openItemMenu = false
                        ImGui.openPopup(ITEM_MENU)
                    }
                    renderContextMenu()
                    EmptySpaceMenu.render(stringManager, "##project_empty_space", EmptySpaceItem.PROJECT, ::onEmptySpace)
                    handleInlineInput()
                }
                ImGui.endChild()
                separator()
                renderStatusBar()
            }
            reveal.done()
        }
        end()
        reduceMesh.render()
    }

    /** Header strip tools (EDT-51 §2.2): the filter box, then Refresh; `?` is drawn after them. */
    private fun renderHeaderTools() {
        val refresh = "${Icons.ARROW_ROTATE}##project_refresh"
        ImGui.setNextItemWidth((ImGui.getContentRegionAvailX() - WindowHeader.trailingWidth(refresh)).coerceAtLeast(80f))
        inputTextWithHint("##project_search", "${Icons.SEARCH} ${stringManager.getString("lbl.filter")}...", searchText)
        sameLine()
        if (stringManager.tippedWith(ImGui.button(refresh), "context.browser.refresh.tooltip")) {
            needsRefresh = true
        }
    }

    private fun onEmptySpace(item: EmptySpaceItem) {
        val root = projectManager.getProjectDirectory() ?: return
        when (item) {
            EmptySpaceItem.NEW_FOLDER -> showCreateDialog(isDirectory = true)
            EmptySpaceItem.NEW_FILE -> showCreateDialog(isDirectory = false)
            EmptySpaceItem.REFRESH -> needsRefresh = true
            EmptySpaceItem.SHOW_FOLDER -> openInExplorer(root)
            EmptySpaceItem.COPY_FOLDER_PATH -> copyPathToClipboard(root.absolutePath)
            // Offered by the Asset Browser only (EDT-80, EDT-153); not in this window's menu
            EmptySpaceItem.NEW_SHADER, EmptySpaceItem.CITY_FROM_OSM, EmptySpaceItem.NEW_ITEM, EmptySpaceItem.NEW_DAMAGE_TYPES -> Unit
        }
    }

    private fun renderTree() {
        val filter = searchText.get().trim()
        val shown = if (filter.isEmpty()) treeCache.size else treeCache.count { matchesFilter(it, filter) }
        when (BrowserEmptyState.of(treeCache.size, shown)) {
            BrowserEmptyState.NONE -> Unit
            BrowserEmptyState.NOTHING_YET -> return EmptyState.nothingYet(stringManager, Icons.FOLDER, "empty.project_files", "empty.project_files.hint")
            BrowserEmptyState.NO_RESULTS -> return EmptyState.noResults(stringManager) { searchText.set("") }
        }
        for (item in treeCache) {
            renderTreeNode(item, filter)
        }
    }

    private fun renderTreeNode(item: FileSystemItem, filter: String) {
        // Apply filter: show item if it matches or a descendant matches
        if (filter.isNotEmpty() && !matchesFilter(item, filter)) return

        pushID(item.path)

        if (item.type == FileType.FOLDER) {
            renderFolderNode(item, filter)
        } else {
            renderFileNode(item)
        }

        popID()
    }

    private fun renderFolderNode(item: FileSystemItem, filter: String) {
        val isExpanded = expandedPaths.contains(item.path)

        // Auto-expand if filter matches a descendant
        if (filter.isNotEmpty() && item.children.any { matchesFilter(it, filter) }) {
            expandedPaths.add(item.path)
        }

        val starIcon = if (item.isFavorite) "${Icons.STAR} " else ""
        val headerLabel = "${starIcon}${Icons.FOLDER} ${item.name}"

        if (reveal.shouldOpen(item.path)) ImGui.setNextItemOpen(true)
        val opened = treeNodeEx(item.path, 0, headerLabel)

        if (ImGui.beginDragDropTarget()) {
            ImGui.acceptDragDropPayload<String>("FILE_PATH")?.let { dragged ->
                if (dragged != item.path) eventSystem.publish(MoveFileRequested(dragged, item.path))
            }
            ImGui.endDragDropTarget()
        }

        if (isItemClicked(1)) {
            contextTargetItem = item
            openItemMenu = true
        }

        // Double-click to expand/collapse
        if (isItemClicked() && getIO().mouseClickedCount[0] == 2) {
            if (isExpanded) expandedPaths.remove(item.path)
            else expandedPaths.add(item.path)
        }

        if (opened) {
            if (item.children.isEmpty()) MImGui.textDisabled(stringManager.getString("empty.folder"))
            for (child in item.children) {
                renderTreeNode(child, filter)
            }
            treePop()
        }
    }

    private fun renderFileNode(item: FileSystemItem) {
        val icon = FileTypeResolver.getIcon(item.type)
        val starPrefix = if (item.isFavorite) "${Icons.STAR} " else ""
        val label = "$starPrefix$icon ${item.name}"

        val isSelected = reveal.isSelected(item.path)
        val selectableFlags = ImGuiSelectableFlags.SpanAllColumns

        val labelStart = ImGui.getCursorScreenPosX() // the item rect spans the row; the name starts here
        if (selectable(label, isSelected, selectableFlags)) {
            reveal.select(item.path)
            eventSystem.publish(FileSystemEvent.FileSelected(item.path))
        }
        if (reveal.isTarget(item.path)) {
            ImGui.setScrollHereY(0.5f)
            // EDT-129: a deep file's name may start or end out of view: bring its start to the left edge
            val start = labelStart
            val end = start + ImGui.calcTextSize(label).x
            val left = ImGui.getWindowPosX()
            if (start < left || end > left + ImGui.getWindowWidth()) ImGui.setScrollX(ImGui.getScrollX() + start - left - ImGui.getStyle().windowPaddingX)
        }

        if (isItemClicked(1)) {
            contextTargetItem = item
            openItemMenu = true
        }

        // Double-click action
        if (isItemClicked() && getIO().mouseClickedCount[0] == 2) {
            handleDoubleClick(item)
        }

        // Drag-drop source for internal dragging
        if (beginDragDropSource()) {
            setDragDropPayload("FILE_PATH", item.path)
            text(stringManager.getString("ctx.project.drag_tooltip", item.name))
            endDragDropSource()
        }
    }

    private fun matchesFilter(item: FileSystemItem, filter: String): Boolean {
        if (item.name.contains(filter, ignoreCase = true)) return true
        if (item.type == FileType.FOLDER) {
            return item.children.any { matchesFilter(it, filter) }
        }
        return false
    }

    private fun handleDoubleClick(item: FileSystemItem) {
        when (item.type) {
            // ANI-14: a .skanim clip opens in the Animation Editor; other animation files go to the system.
            FileType.ANIMATION -> {
                if (opensInAnimationEditor(item.file)) eventSystem.publish(OpenAnimationClip(item.file.path))
                else openInExternalEditor(item.file)
            }
            FileType.SCENE -> {
                logger.logEditor("Opening scene: ${item.file.name}")
                eventSystem.publish(SceneAction.OpenSceneFile(item.file))
            }
            // ECS-23: a prefab opens in its own prefab stage, not in the system's text editor.
            FileType.PREFAB -> {
                logger.logEditor("Opening prefab: ${item.file.name}")
                eventSystem.publish(PrefabAction.OpenEditScene(item.file))
            }
            FileType.SCRIPT_KOTLIN -> {
                if (item.file.extension.equals(ScriptTemplates.EXTENSION, ignoreCase = true)) {
                    eventSystem.publish(ScriptEditorAction.Open(item.file))
                    eventSystem.publish(WindowAction.Show(ScriptEditorActionHandler.WINDOW))
                } else {
                    openInExternalEditor(item.file)
                }
            }
            FileType.SHADER -> {
                eventSystem.publish(ScriptEditorAction.Open(item.file))
                eventSystem.publish(WindowAction.Show(ScriptEditorActionHandler.WINDOW))
            }
            FileType.SCRIPT_JAVA, FileType.JSON,
            FileType.CONFIG, FileType.TEXT, FileType.UNKNOWN -> {
                openInExternalEditor(item.file)
            }
            else -> {
                openInExternalEditor(item.file)
            }
        }
    }

    private fun openInExternalEditor(file: File) {
        if (Desktop.isDesktopSupported()) {
            try {
                Desktop.getDesktop().edit(file)
            } catch (e: UnsupportedOperationException) {
                try {
                    Desktop.getDesktop().open(file.parentFile)
                } catch (e: IOException) {
                    logger.logEditor("Cannot open file: ${e.message}")
                }
            } catch (e: IOException) {
                logger.logEditor("Cannot open file: ${e.message}")
            }
        }
    }

    private fun renderContextMenu() {
        if (ImGui.beginPopup(ITEM_MENU)) {
            val target = contextTargetItem
            if (target != null) {
                when (target.type) {
                    FileType.FOLDER -> {
                        if (stringManager.tipped(menuItem("${Icons.FOLDER} ${stringManager.getString("context.project.new_folder")}"), "context.project.new_folder")) {
                            showCreateDialog(isDirectory = true, target)
                        }
                        if (stringManager.tipped(menuItem("${Icons.PLUS} ${stringManager.getString("context.project.new_file")}"), "context.project.new_file")) {
                            showCreateDialog(isDirectory = false, target)
                        }
                        separator()
                        if (stringManager.tippedWith(menuItem("${Icons.STAR} ${if (target.isFavorite)
                            stringManager.getString("context.project.remove_favorite")
                            else stringManager.getString("context.project.add_favorite")}"), "context.project.toggle_favorite.tooltip")) {
                            fileSystemScanner.toggleFavorite(target.path)
                            needsRefresh = true
                        }
                        separator()
                        if (stringManager.tipped(menuItem("${Icons.EDIT} ${stringManager.getString("context.project.rename")}"), "context.project.rename")) {
                            startRename(target)
                        }
                        if (stringManager.tipped(menuItem("${Icons.TRASH} ${stringManager.getString("context.project.delete")}"), "context.project.delete")) {
                            deleteItem(target)
                        }
                        separator()
                        if (stringManager.tipped(menuItem("${Icons.EXTERNAL_LINK} ${stringManager.getString("context.project.show_in_explorer")}"), "context.project.show_in_explorer")) {
                            openInExplorer(target.file)
                        }
                        if (stringManager.tipped(menuItem("${Icons.COPY} ${stringManager.getString("context.project.copy_path")}"), "context.project.copy_path")) {
                            copyPathToClipboard(target.path)
                        }
                    }
                    else -> {
                        // File context menu
                        // Open action for scene files
                        if (target.type == FileType.SCENE) {
                            if (stringManager.tipped(menuItem("${Icons.FOLDER_OPEN} ${stringManager.getString("context.project.open")}"), "context.project.open")) {
                                handleDoubleClick(target)
                            }
                            separator()
                        }
                        // Show GUID if asset has one
                        if (target.assetGuid != null) {
                            if (stringManager.tipped(menuItem("${Icons.COPY} ${stringManager.getString("context.project.copy_guid")}"), "context.project.copy_guid")) {
                                copyPathToClipboard(target.assetGuid)
                                logger.logEditor("Copied GUID: ${target.assetGuid}")
                            }
                            separator()
                        }
                        if (stringManager.tippedWith(menuItem("${Icons.STAR} ${if (target.isFavorite)
                            stringManager.getString("context.project.remove_favorite")
                            else stringManager.getString("context.project.add_favorite")}"), "context.project.toggle_favorite.tooltip")) {
                            fileSystemScanner.toggleFavorite(target.path)
                            needsRefresh = true
                        }
                        separator()
                        if (stringManager.tipped(menuItem("${Icons.EDIT} ${stringManager.getString("context.project.rename")}"), "context.project.rename")) {
                            startRename(target)
                        }
                        if (target.assetGuid != null) {
                            if (stringManager.tipped(menuItem("${Icons.ARROW_ROTATE} ${stringManager.getString("context.project.reimport")}"), "context.project.reimport")) {
                                reimportAsset(target)
                            }
                            separator()
                        }
                        if (target.type == FileType.MODEL_3D) {
                            if (stringManager.tipped(menuItem("${Icons.CUBE} ${stringManager.getString("context.project.reduce_mesh")}"), "context.project.reduce_mesh")) {
                                reduceMesh.show(target.file)
                            }
                            separator()
                        }
                        if (stringManager.tipped(menuItem("${Icons.TRASH} ${stringManager.getString("context.project.delete")}"), "context.project.delete")) {
                            deleteItem(target)
                        }
                        separator()
                        if (stringManager.tipped(menuItem("${Icons.EXTERNAL_LINK} ${stringManager.getString("context.project.open_external")}"), "context.project.open_external")) {
                            openInExternalEditor(target.file)
                        }
                        if (stringManager.tipped(menuItem("${Icons.EXTERNAL_LINK} ${stringManager.getString("context.project.show_in_explorer")}"), "context.project.show_in_explorer")) {
                            openInExplorer(target.file.parentFile)
                        }
                        if (stringManager.tipped(menuItem("${Icons.COPY} ${stringManager.getString("context.project.copy_path")}"), "context.project.copy_path")) {
                            copyPathToClipboard(target.path)
                        }
                    }
                }
            }

            endPopup()
        }
    }

    companion object {
        private const val ITEM_MENU = "##project_item_menu"

        /** A double-click opens [file] in the Animation Editor (ANI-14): `.skanim` clips only. */
        fun opensInAnimationEditor(file: File): Boolean = file.extension.equals("skanim", ignoreCase = true)
    }

    private fun showCreateDialog(isDirectory: Boolean, parent: FileSystemItem? = null) {
        val targetDir = parent?.file ?: projectManager.getProjectDirectory() ?: return
        creatingInPath = targetDir.absolutePath
        creatingIsDir = isDirectory
        createInput.set(
            if (isDirectory) {
                stringManager.getString("context.project.default_new_folder")
            } else {
                stringManager.getString("context.project.default_new_file")
            }
        )
    }

    private fun startRename(item: FileSystemItem) {
        renamingItemPath = item.path
        renameInput.set(item.name)
        renameFinished = false
    }

    private fun deleteItem(item: FileSystemItem) {
        eventSystem.publish(DeleteFileRequested(item.path))
        needsRefresh = true
    }

    /** Only `.blend` files have a source to import from today (EDT-66, BlenderSync); other assets just log. */
    private fun reimportAsset(item: FileSystemItem) {
        val guid = item.assetGuid ?: return
        if (item.file.extension.equals("blend", ignoreCase = true)) {
            eventSystem.publish(FileSystemEvent.ReimportRequested(item.path))
        } else {
            logger.logEditor("Reimport requested for: ${item.name} (GUID: ${guid.take(8)}...): nothing to import it from")
        }
        needsRefresh = true
    }

    private fun openInExplorer(file: File) {
        if (Desktop.isDesktopSupported()) {
            try {
                Desktop.getDesktop().open(file)
            } catch (e: Exception) {
                logger.logEditor("Cannot open explorer: ${e.message}")
            }
        }
    }

    private fun copyPathToClipboard(path: String) {
        val toolkit = Toolkit.getDefaultToolkit()
        val clipboard = toolkit.systemClipboard
        clipboard.setContents(StringSelection(path), null)
        logger.logEditor("Copied path to clipboard: $path")
    }

    // ─────────────────────────────────────────────────────────
    // Inline input handling (create/rename)
    // ─────────────────────────────────────────────────────────
    private fun handleInlineInput() {
        // Handle create input
        creatingInPath?.let { path ->
            pushID("inline_create")
            text(
                if (creatingIsDir) {
                    stringManager.getString("lbl.project.inline_new_folder")
                } else {
                    stringManager.getString("lbl.project.inline_new_file")
                }
            )
            sameLine()
            pushItemWidth(150f)
            val enterPressed = inputText("##create_input", createInput)
            if (isKeyPressed(GLFW.GLFW_KEY_ENTER) || enterPressed) {
                val name = createInput.get().trim()
                if (name.isNotEmpty()) {
                    val newFile = File(path, name)
                    eventSystem.publish(CreateFileRequested(newFile.absolutePath, creatingIsDir))
                    needsRefresh = true
                }
                creatingInPath = null
            }
            if (isKeyPressed(GLFW.GLFW_KEY_ESCAPE)) {
                creatingInPath = null
            }
            popItemWidth()
            popID()
        }

        // Handle rename input
        renamingItemPath?.let { path ->
            if (!renameFinished) {
                pushID("inline_rename")
                text(stringManager.getString("lbl.project.inline_rename"))
                sameLine()
                pushItemWidth(150f)
                val enterPressed = inputText("##rename_input", renameInput)
                if (isKeyPressed(GLFW.GLFW_KEY_ENTER) || enterPressed) {
                    val newName = renameInput.get().trim()
                    if (newName.isNotEmpty()) {
                        eventSystem.publish(RenameFileRequested(path, newName))
                        needsRefresh = true
                    }
                    renamingItemPath = null
                    renameFinished = true
                }
                if (isKeyPressed(GLFW.GLFW_KEY_ESCAPE)) {
                    renamingItemPath = null
                    renameFinished = true
                }
                popItemWidth()
                popID()
            }
        }
    }

    private fun renderStatusBar() {
        // Only recalculate when tree changes (avoids O(n) traversals every frame)
        val currentVersion = statusTreeVersion
        if (currentVersion != statusTreeCacheVersion) {
            statusFileCount = countFiles(treeCache)
            statusFolderCount = countFolders(treeCache)
            statusTotalSize = treeCache.sumOf { it.size }
            statusTreeCacheVersion = currentVersion
        }

        val sizeStr = formatFileSize(statusTotalSize)
        val filter = searchText.get().trim()
        val filterInfo = if (filter.isNotEmpty()) " (${stringManager.getString("lbl.filtered")})" else ""

        textColored(
            0.5f,
            0.5f,
            0.5f,
            1.0f,
            stringManager.getString(
                "lbl.project.status_bar",
                Icons.FOLDER,
                statusFolderCount,
                Icons.PLUS,
                statusFileCount,
                filterInfo,
                sizeStr
            )
        )
    }

    private var statusTreeCacheVersion = 0

    private fun countFiles(items: List<FileSystemItem>): Int =
        items.sumOf { if (it.type != FileType.FOLDER) 1 + countFiles(it.children) else countFiles(it.children) }

    private fun countFolders(items: List<FileSystemItem>): Int =
        items.sumOf { if (it.type == FileType.FOLDER) 1 + countFolders(it.children) else countFolders(it.children) }

    private fun formatFileSize(bytes: Long): String = when {
        bytes < 1024 -> stringManager.getString("lbl.project.size.bytes", bytes)
        bytes < 1024 * 1024 -> stringManager.getString("lbl.project.size.kb", bytes / 1024)
        else -> stringManager.getString("lbl.project.size.mb", bytes / (1024.0 * 1024.0))
    }
}
