package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.data.FileSystemItem
import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.imgui.ContextMenu
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.WindowHeader
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.editor.scripting.code.CodeFileKind
import com.pafoid.skate.editor.scripting.code.CodeTemplates
import com.pafoid.skate.editor.systems.FileSystemScanner
import com.pafoid.skate.editor.systems.FileTypeResolver
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.ImportCacheActions
import com.pafoid.skate.editor.ui.actions.ProjectFilesControls
import com.pafoid.skate.editor.ui.windows.assetBrowser.BrowserEmptyState
import com.pafoid.skate.editor.ui.windows.assetBrowser.EmptySpaceItem
import com.pafoid.skate.editor.ui.windows.assetBrowser.EmptySpaceMenu
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.modules.CODE_DIR
import imgui.flag.ImGuiSelectableFlags
import imgui.flag.ImGuiWindowFlags
import imgui.internal.ImGui
import imgui.internal.ImGui.beginDragDropSource
import imgui.internal.ImGui.end
import imgui.internal.ImGui.endDragDropSource
import imgui.internal.ImGui.endPopup
import imgui.internal.ImGui.getIO
import imgui.internal.ImGui.inputTextWithHint
import imgui.internal.ImGui.isItemClicked
import imgui.internal.ImGui.menuItem
import imgui.internal.ImGui.popID
import imgui.internal.ImGui.pushID
import imgui.internal.ImGui.sameLine
import imgui.internal.ImGui.selectable
import imgui.internal.ImGui.separator
import imgui.internal.ImGui.setDragDropPayload
import imgui.internal.ImGui.text
import imgui.internal.ImGui.textColored
import imgui.internal.ImGui.treeNodeEx
import imgui.internal.ImGui.treePop
import imgui.type.ImString
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.io.IOException

class ProjectWindow(
    engine: Engine,
    private val projectManager: ProjectManager,
    private val reimport: (File) -> Unit = {},
) : EditorWindow("window.project", true) {
    private val eventSystem = engine.eventSystem
    private val sceneManager = engine.sceneManager
    private val stringManager = engine.stringManager
    private val logger = engine.logger

    private val fileSystemScanner = FileSystemScanner(projectManager, logger, engine.serializer)
    private val searchText = ImString("", 256)
    private var treeCache: List<FileSystemItem> = emptyList()
    private var needsRefresh = true

    private var lastOperationError: String? = null

    init {
        eventSystem.subscribe<FileSystemEvent.FileSystemOperationFailed> { event ->
            lastOperationError = stringManager.getString("lbl.project.filesystem_error", event.operation, event.reason)
        }
        eventSystem.subscribe<FileSystemEvent.FileSystemChangedEvent> {
            lastOperationError = null
            needsRefresh = true
        }
        EditorViews.projectFiles = object : ProjectFilesControls {
            override fun reveal(path: String) {
                reveal.request(path)
                needsRefresh = true
            }
        }
    }

    private var statusFileCount = 0
    private var statusFolderCount = 0
    private var statusTotalSize = 0L
    private var statusTreeVersion = 0

    private var nameField: InlineNameField? = null

    private val reveal = ProjectReveal()

    private val reduceMesh = ReduceMeshModal(stringManager, StepExecutor.Jobs(engine.jobSystem)) { files ->
        needsRefresh = true
        files.forEach { logger.logEditor("Wrote ${it.path}") }
    }

    private val expandedPaths = mutableSetOf<String>()

    private var contextTargetItem: FileSystemItem? = null

    override val icon: String = Icons.FOLDER

    override val relatedWindows: List<String> = listOf("window.asset_browser", "window.hierarchy")

    internal var treeScrollXLastFrame = 0f to 0f
        private set

    private var openItemMenu = false

    override fun imgui() {
        if (!isOpen.get()) return

        if (reveal.wantsFocus) {
            ImGui.setNextWindowFocus()
            reveal.focusTaken()
        }
        if (beginWindow(stringManager)) {
            if (needsRefresh) {
                treeCache = fileSystemScanner.scanProject()
                needsRefresh = false
                statusTreeVersion++
            }

            header(stringManager, if (projectManager.hasProject()) ({ renderHeaderTools() }) else null)

            lastOperationError?.let { errorMsg ->
                MImGui.errorText("${Icons.WINDOW_CLOSE} $errorMsg")
                separator()
            }

            if (reveal.filterHidesTarget(searchText.get())) searchText.set("")

            if (!projectManager.hasProject()) {
                EmptyState.noProject(stringManager)
            } else {
                if (ImGui.beginChild("##project_tree", 0f, -ImGui.getFrameHeightWithSpacing(), false, ImGuiWindowFlags.HorizontalScrollbar)) {
                    renderTree()
                    treeScrollXLastFrame = ImGui.getScrollX() to ImGui.getScrollMaxX()
                    if (openItemMenu) {
                        openItemMenu = false
                        ImGui.openPopup(ITEM_MENU)
                    }
                    renderContextMenu()
                    EmptySpaceMenu.render(stringManager, "##project_empty_space", EmptySpaceItem.PROJECT, { newCodeFileMenu(null) }, ::onEmptySpace)
                    if (nameField?.render() == true) nameField = null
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
            EmptySpaceItem.NEW_SHADER, EmptySpaceItem.CITY_FROM_OSM, EmptySpaceItem.NEW_ITEM,
            EmptySpaceItem.NEW_DAMAGE_TYPES, EmptySpaceItem.NEW_SURFACE -> Unit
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

        if (filter.isNotEmpty() && item.children.any { matchesFilter(it, filter) }) {
            expandedPaths.add(item.path)
        }

        val starIcon = if (item.isFavorite) "${Icons.STAR} " else ""
        val folderIcon = if (CodeTemplates.isCodeFile(item.file, projectManager.getProjectDirectory())) Icons.FILE_CODE else Icons.FOLDER
        val headerLabel = "${starIcon}$folderIcon ${item.name}"

        if (reveal.shouldOpen(item.path)) ImGui.setNextItemOpen(true)
        val opened = treeNodeEx(item.path, 0, headerLabel)
        UiProbe.item(null, item.name, value = if (opened) "open" else "closed")

        if (ImGui.beginDragDropTarget()) {
            ImGui.acceptDragDropPayload<String>("FILE_PATH")?.let { dragged ->
                if (dragged != item.path) EditorViews.project.moveFile(dragged, item.path)
            }
            ImGui.endDragDropTarget()
        }

        if (isItemClicked(1)) {
            contextTargetItem = item
            openItemMenu = true
        }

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

        val labelStart = ImGui.getCursorScreenPosX()
        if (selectable(label, isSelected, selectableFlags)) {
            reveal.select(item.path)
            eventSystem.publish(FileSystemEvent.FileSelected(item.path))
        }
        UiProbe.item(null, item.name, value = if (isSelected) "selected" else null)
        if (reveal.isTarget(item.path)) {
            ImGui.setScrollHereY(0.5f)
            val start = labelStart
            val end = start + ImGui.calcTextSize(label).x
            val left = ImGui.getWindowPosX()
            if (start < left || end > left + ImGui.getWindowWidth()) ImGui.setScrollX(ImGui.getScrollX() + start - left - ImGui.getStyle().windowPaddingX)
        }

        if (isItemClicked(1)) {
            contextTargetItem = item
            openItemMenu = true
        }

        if (isItemClicked() && getIO().mouseClickedCount[0] == 2) {
            handleDoubleClick(item)
        }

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
        if (item.type != FileType.FOLDER && opensInScriptEditor(item.file, projectManager.getProjectDirectory())) {
            EditorViews.scripts.open(item.file)
            return
        }
        when (item.type) {
            FileType.ANIMATION -> {
                if (opensInAnimationEditor(item.file)) {
                    EditorViews.animationClips.open(item.file.path)
                } else {
                    openInExternalEditor(item.file)
                }
            }
            FileType.SCENE -> {
                logger.logEditor("Opening scene: ${item.file.name}")
                EditorViews.scenes.openFile(item.file)
            }
            FileType.PREFAB -> {
                logger.logEditor("Opening prefab: ${item.file.name}")
                sceneManager.openPrefab(item.file)
            }
            FileType.SHADER -> {
                EditorViews.scripts.open(item.file)
            }
            FileType.SCRIPT_KOTLIN, FileType.SCRIPT_JAVA, FileType.JSON,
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
        if (ContextMenu.begin(ITEM_MENU)) {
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
                        if (CodeTemplates.isCodeFile(target.file, projectManager.getProjectDirectory())) newCodeFileMenu(target)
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
                        if (target.type == FileType.SCENE) {
                            if (stringManager.tipped(menuItem("${Icons.FOLDER_OPEN} ${stringManager.getString("context.project.open")}"), "context.project.open")) {
                                handleDoubleClick(target)
                            }
                            separator()
                        }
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
                        if (ImportCacheActions.canReimport(target.file)) {
                            if (stringManager.tipped(menuItem("${Icons.ARROW_ROTATE} ${stringManager.getString("context.project.reimport")}"), "context.project.reimport")) {
                                reimport(target.file)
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

        fun opensInAnimationEditor(file: File): Boolean = file.extension.equals("skanim", ignoreCase = true)

        fun opensInScriptEditor(file: File, projectDir: File?): Boolean =
            file.extension.lowercase() in ScriptLanguage.ALL_EXTENSIONS || CodeTemplates.isCodeFile(file, projectDir)
    }

    private fun showCreateDialog(isDirectory: Boolean, parent: FileSystemItem? = null) {
        val targetDir = parent?.file ?: projectManager.getProjectDirectory() ?: return
        val kind = if (isDirectory) "new_folder" else "new_file"
        val label = stringManager.getString("lbl.project.inline_$kind")
        nameField = InlineNameField(label, stringManager.getString("context.project.default_$kind")) { name ->
            EditorViews.project.createFile(File(targetDir.absolutePath, name).absolutePath, isDirectory)
            needsRefresh = true
        }
    }

    private fun newCodeFileMenu(folder: FileSystemItem?) {
        val root = projectManager.getProjectDirectory() ?: return
        if (!stringManager.tipped(ImGui.beginMenu("${Icons.FILE_CODE} ${stringManager.getString("context.project.new_code")}###new_code_file"), "context.project.new_code")) return
        CodeFileKind.entries.forEach { kind ->
            if (stringManager.tipped(menuItem(stringManager.getString(kind.labelKey)), kind.labelKey)) {
                val targetDir = (folder?.file ?: File(root, CODE_DIR)).absoluteFile
                val kindName = stringManager.getString(kind.labelKey)
                val label = stringManager.getString("lbl.project.inline_new_code", kindName)
                nameField = InlineNameField(label, stringManager.getString("${kind.labelKey}.default_name")) { name ->
                    EditorViews.code.newFile(targetDir, kind, name)
                    needsRefresh = true
                }
            }
        }
        ImGui.endMenu()
    }

    private fun startRename(item: FileSystemItem) {
        nameField = InlineNameField(stringManager.getString("lbl.project.inline_rename"), item.name) { name ->
            if (name != item.name) {
                EditorViews.project.renameFile(item.path, name)
                needsRefresh = true
            }
        }
    }

    private fun deleteItem(item: FileSystemItem) {
        EditorViews.project.deleteFile(item.path)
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

    private fun renderStatusBar() {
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
