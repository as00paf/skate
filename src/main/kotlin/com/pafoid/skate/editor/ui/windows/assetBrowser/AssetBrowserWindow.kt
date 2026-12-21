package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.assets.ProjectShaders
import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.events.EngineAssetAction
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.events.WindowAction
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.WindowHeader
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.windows.assets.NewGameplayAsset
import com.pafoid.skate.editor.ui.windows.osm.CityImportWindow
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.type.ImString
import java.io.File

class AssetBrowserWindow(
    private val engine: Engine,
    private val undoRedoManager: UndoRedoManager,
) : EditorWindow("window.asset_browser", true) {
    private val stringManager = engine.stringManager

    private val tabs: Map<AssetFolder, AssetBrowserTab> = createTabs(engine, undoRedoManager)

    private val listing = AssetBrowserListing()
    private val scan = AssetBrowserScan(
        runIO = { job -> engine.jobSystem.runIO { job() } },
        build = { listing.build(engine.assetsManager.paths.projectRoot) },
        publish = { scanned ->
            found = scanned
            publishEntries()
            updatable = EngineCopyMenu.updatable(scanned.values.flatten())
        },
    )

    private val events = engine.eventSystem

    private val sourceState = AssetSourceState()

    private var found: Map<AssetFolder, List<BrowserEntry>> = emptyMap()

    private var updatable: List<File> = emptyList()

    /** The set the user dismissed; the banner comes back when the set changes or a project opens. */
    private var dismissed: Set<File>? = null

    private var searchText = ImString(256)

    init {
        val newShader = {
            engine.assetsManager.paths.projectRoot?.let { ProjectShaders.requestNewShader(it, engine.eventSystem) }
            Unit
        }
        tabs.values.forEach {
            it.onNewShader = newShader
            it.requestRefresh = scan::request
            it.sourceState = sourceState
        }
        tabs[AssetFolder.MODELS]?.onCityImport = { engine.eventSystem.publish(WindowAction.Show(CityImportWindow.NAME)) }
        // New Item (Items tab) and New Damage Types (Data tab)
        tabs.forEach { (folder, tab) ->
            val asset = NewGameplayAsset.forFolder(folder) ?: return@forEach
            val item = if (asset == NewGameplayAsset.ITEM) EmptySpaceItem.NEW_ITEM else EmptySpaceItem.NEW_DAMAGE_TYPES
            tab.newAsset = item to { engine.assetsManager.paths.projectRoot?.let { asset.request(it, engine.eventSystem) }; Unit }
        }
        refreshAssets()
        AssetBrowserRefresh.subscribe(engine.eventSystem, ::refreshAssets)
        events.subscribe<ProjectEvent.Opened> { dismissed = null }
    }

    fun refreshAssets() = scan.request()

    private fun publishEntries() {
        val hasProject = engine.assetsManager.paths.projectRoot != null
        tabs.forEach { (folder, tab) ->
            tab.entries = AssetSourceFilter.apply(found[folder].orEmpty(), sourceState.source, hasProject)
        }
    }

    override val icon: String = Icons.FILE_IMAGE

    override val relatedWindows: List<String> = listOf("window.project", "window.properties")

    override fun imgui() {
        scan.update()
        if (beginWindow(stringManager)) {
            header(stringManager) { renderHeaderTools() }
            sourceSwitch()
            updatesBanner()

            if (ImGui.beginTabBar("AssetBrowserTabs")) {
                tabs.forEach { (folder, tab) ->
                    val label = stringManager.label(AssetBrowserTabs.labelKey(folder), "${AssetBrowserTabs.icon(folder)} ")
                    val selected = ImGui.beginTabItem(label)
                    val key = AssetBrowserTabs.labelKey(folder)
                    UiProbe.item(key, stringManager.getString(key), folder.dirName, if (selected) "selected" else null)
                    if (selected) {
                        tab.imgui(folder.name.lowercase(), searchText)
                        ImGui.endTabItem()
                    }
                }
                ImGui.endTabBar()
            }
        }
        ImGui.end()
    }
    companion object {
        /** The window's tabs, by folder; shared with the select guard test so it clicks through exactly these. */
        fun createTabs(engine: Engine, undoRedoManager: UndoRedoManager): Map<AssetFolder, AssetBrowserTab> =
            AssetBrowserTabs.ORDER.associateWith { folder ->
                when (folder) {
                    AssetFolder.ANIMATIONS -> AnimationsTab(engine, engine.stringManager)
                    AssetFolder.TEXTURES -> TexturesTab(engine.stringManager, engine)
                    AssetFolder.SOUNDS -> SoundsTab(engine, engine.stringManager)
                    AssetFolder.PREFABS -> PrefabsTab(engine, engine.stringManager)
                    else -> FileListTab(
                        folder, engine.assetsManager, engine.stringManager, engine.eventSystem,
                        // A project's physics backend is the factory's default while it is open (outdated cities)
                        cities = CityEntries { if (engine.assetsManager.paths.projectRoot != null) Physics3DFactory.defaultBackend else null },
                        modelThumbnails = if (folder == AssetFolder.MODELS) ModelThumbnails(engine) else null,
                    )
                }
            }
    }

    private fun sourceSwitch() {
        if (engine.assetsManager.paths.projectRoot == null) return
        for (source in AssetSource.entries) {
            val selected = sourceState.source == source
            if (selected) ImGui.pushStyleColor(ImGuiCol.Button, ImGui.getColorU32(ImGuiCol.ButtonActive))
            val clicked = stringManager.tipped(ImGui.smallButton(stringManager.label(source.labelKey)), source.labelKey)
            if (selected) ImGui.popStyleColor()
            UiProbe.item(source.labelKey, stringManager.getString(source.labelKey), if (selected) "selected" else null)
            if (clicked && !selected) {
                sourceState.source = source
                publishEntries()
            }
            ImGui.sameLine()
        }
        ImGui.newLine()
    }

    private fun updatesBanner() {
        val files = updatable
        if (files.isEmpty() || dismissed == files.toSet()) return
        MImGui.warningText("${Icons.ARROW_DOWN} " + stringManager.getString("lbl.asset_browser.engine_updates", files.size))
        Tooltips.show(stringManager, "lbl.asset_browser.engine_updates.tooltip")
        ImGui.sameLine()
        if (stringManager.tipped(ImGui.smallButton(stringManager.label("btn.asset_browser.update_engine_defaults", "${Icons.ARROW_DOWN} ")), "btn.asset_browser.update_engine_defaults")) {
            events.publish(EngineAssetAction.ReplaceWithEngine(files))
        }
        ImGui.sameLine()
        if (stringManager.tipped(ImGui.smallButton(stringManager.label("btn.asset_browser.dismiss_engine_updates")), "btn.asset_browser.dismiss_engine_updates")) {
            dismissed = files.toSet()
        }
    }

    private fun renderHeaderTools() {
        val refresh = "${Icons.ARROW_ROTATE}##asset_browser_refresh"
        ImGui.setNextItemWidth((ImGui.getContentRegionAvailX() - WindowHeader.trailingWidth(refresh)).coerceAtLeast(80f))
        ImGui.inputTextWithHint("##asset_browser_search", "${Icons.SEARCH} ${stringManager.getString("lbl.search")}...", searchText)
        UiProbe.item("lbl.search", stringManager.getString("lbl.search"), value = searchText.get())
        Tooltips.show(stringManager, "tooltip.search_assets")
        ImGui.sameLine()
        if (stringManager.tippedWith(ImGui.button(refresh), "tooltip.refresh_assets")) {
            refreshAssets()
        }
    }
}
