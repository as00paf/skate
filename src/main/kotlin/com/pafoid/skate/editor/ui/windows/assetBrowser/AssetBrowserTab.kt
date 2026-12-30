package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiTableColumnFlags
import imgui.flag.ImGuiTableFlags
import imgui.type.ImString
import java.awt.Desktop
import java.io.File

abstract class AssetBrowserTab(
    protected val assetsManager: AssetsManager,
    protected val stringManager: StringManager
) {
    @Volatile
    var entries: List<BrowserEntry> = emptyList()

    var requestRefresh: () -> Unit = {}

    var isLoading: () -> Boolean = { false }

    var sourceState = AssetSourceState()

    protected open fun visible(entries: List<BrowserEntry>): List<BrowserEntry> = entries

    private var scannedProject: File? = null
    private var scanned = false

    open fun imgui(label: String, searchText: ImString) {
        refreshOnProjectChange()
        pumpPreviews()
        content(label) {
            renderSourceNote()
            renderToolbar()
            val listed = visible(entries)
            val shown = listed.filter { it.name.contains(searchText.get(), ignoreCase = true) }
            if (renderEmptyState(listed.size, shown.size, searchText)) return@content
            val available = ImGui.getContentRegionAvailX()
            val cellPadding = 2 * ImGui.getStyle().cellPaddingX
            val numColumns = TileGrid.columns(available, TILE_SIZE + cellPadding)
            if (ImGui.beginTable("##${label}_table", numColumns, ImGuiTableFlags.SizingFixedFit)) {
                val columnWidth = available / numColumns - cellPadding
                repeat(numColumns) { ImGui.tableSetupColumn("##c$it", ImGuiTableColumnFlags.WidthFixed, columnWidth) }
                for (entry in shown) {
                    ImGui.tableNextColumn()
                    renderFileItem(entry)
                    EngineBadges.render(stringManager, entry, groupedAsEngine())
                }
                ImGui.endTable()
            }
        }
    }

    var onNewShader: (() -> Unit)? = null

    var onCityImport: (() -> Unit)? = null

    var newAsset: Pair<EmptySpaceItem, () -> Unit>? = null

    protected open val folder: File? get() = AssetDiscovery.root(assetsManager.paths.projectRoot)

    protected fun content(label: String, body: () -> Unit) {
        if (ImGui.beginChild("##${label}_content", 0f, 0f)) {
            body()
            val dir = folder
            EmptySpaceMenu.render(stringManager, "##${label}_empty_space", EmptySpaceItem.assetTab(dir != null, hasProject = onNewShader != null && assetsManager.paths.projectRoot != null, cityImport = onCityImport != null, create = newAsset?.first)) { item ->
                when (item) {
                    EmptySpaceItem.NEW_SHADER -> onNewShader?.invoke()
                    EmptySpaceItem.NEW_ITEM, EmptySpaceItem.NEW_DAMAGE_TYPES -> newAsset?.second?.invoke()
                    EmptySpaceItem.CITY_FROM_OSM -> onCityImport?.invoke()
                    EmptySpaceItem.REFRESH -> refreshAssets()
                    EmptySpaceItem.SHOW_FOLDER -> dir?.let(::openFolder)
                    EmptySpaceItem.COPY_FOLDER_PATH -> dir?.let { ImGui.setClipboardText(it.absolutePath) }
                    else -> Unit
                }
            }
        }
        ImGui.endChild()
    }

    protected fun fileItems(entry: BrowserEntry, events: EventSystem?, deletable: Boolean = true) {
        EngineCopyMenu.items(stringManager, events, entry)
        if (deletable && assetsManager.paths.projectRoot != null) DeleteFileItem.render(stringManager, entry)
    }

    private fun openFolder(dir: File) {
        runCatching { if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(dir) }
    }

    protected fun refreshOnProjectChange() {
        val root = assetsManager.paths.projectRoot
        if (scanned && root == scannedProject) return
        scanned = true
        scannedProject = root
        onProjectChanged()
        refreshAssets()
    }

    protected open fun pumpPreviews() {}

    protected open fun onProjectChanged() {}

    protected open fun renderToolbar() {}

    private fun groupedAsEngine() = sourceState.source == AssetSource.ENGINE && assetsManager.paths.projectRoot != null

    private fun renderSourceNote() {
        if (!groupedAsEngine()) return
        ImGui.textDisabled(stringManager.getString("lbl.asset_browser.source.engine_note"))
    }

    protected fun renderEmptyState(total: Int, shown: Int, searchText: ImString): Boolean {
        if (!isLoading()) return renderNothingToShow(total, shown, searchText)
        EmptyState.nothingYet(stringManager, Icons.HOURGLASS_HALF, "empty.assets.loading")
        return true
    }

    private fun renderNothingToShow(total: Int, shown: Int, searchText: ImString): Boolean =
        when (BrowserEmptyState.of(total, shown)) {
            BrowserEmptyState.NONE -> false
            BrowserEmptyState.NOTHING_YET -> { EmptyState.nothingYet(stringManager, Icons.FOLDER, "empty.assets", "empty.assets.hint"); true }
            BrowserEmptyState.NO_RESULTS -> { EmptyState.noResults(stringManager) { searchText.set("") }; true }
        }

    open fun renderFileItem(entry: BrowserEntry) {}

    open fun refreshAssets() = requestRefresh()

    companion object {
        const val TILE_SIZE = 80f
    }
}
