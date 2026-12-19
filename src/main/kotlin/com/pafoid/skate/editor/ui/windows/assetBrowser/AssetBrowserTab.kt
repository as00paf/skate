package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.assets.AssetsManager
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
    /**
     * Listed entries: set whole by the window after its one scan of the assets on an IO worker ([AssetBrowserListing]),
     * so the UI never iterates a list being filled.
     */
    @Volatile
    var entries: List<BrowserEntry> = emptyList()

    /** Set by the window: asks for one rescan of every tab (several requests in a frame make one scan). */
    var requestRefresh: () -> Unit = {}

    /** Set by the window: which of the Project / Engine views is showing. */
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
            val numColumns = TileGrid.columns(available, TILE_SIZE + 2 * ImGui.getStyle().cellPaddingX)
            if (ImGui.beginTable("##${label}_table", numColumns, ImGuiTableFlags.SizingFixedFit)) {
                val columnWidth = available / numColumns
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

    /**
     * Draws [body] in a child that fills the tab, with the right-click menu on its empty space: Refresh, then Show
     * folder and Copy folder path when the tab lists a folder.
     */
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

    /** Uploads previews decoded since the last frame, a few per frame. Main thread, once per frame. */
    protected open fun pumpPreviews() {}

    protected open fun onProjectChanged() {}

    protected open fun renderToolbar() {}

    private fun groupedAsEngine() = sourceState.source == AssetSource.ENGINE && assetsManager.paths.projectRoot != null

    /** The Engine view says once that its files are the engine's, instead of badging every tile. */
    private fun renderSourceNote() {
        if (!groupedAsEngine()) return
        ImGui.textDisabled(stringManager.getString("lbl.asset_browser.source.engine_note"))
    }

    /**
     * Empty state when the tab has no assets, or none matching the search; true when it was shown and the tab has
     * nothing else to draw.
     */
    protected fun renderEmptyState(total: Int, shown: Int, searchText: ImString): Boolean = when (BrowserEmptyState.of(total, shown)) {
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
