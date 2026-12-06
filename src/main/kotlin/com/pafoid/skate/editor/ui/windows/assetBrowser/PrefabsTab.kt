package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.data.PrefabData
import com.pafoid.skate.editor.events.ViewportAction
import com.pafoid.skate.editor.imgui.contextPopupId
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.data.UiConstants.ASSET_BROWSER_ITEM_WIDTH
import com.pafoid.skate.editor.systems.ThumbnailCache
import com.pafoid.skate.engine.assets.loading.AssetState
import com.pafoid.skate.engine.assets.loading.AssetTicket
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.game.prefabs.MaterialType
import com.pafoid.skate.game.prefabs.PrefabCatalog
import com.pafoid.skate.game.prefabs.PrefabCategory
import com.pafoid.skate.game.prefabs.PrefabEntry
import imgui.ImGui
import imgui.flag.ImGuiTableFlags
import imgui.flag.ImGuiTreeNodeFlags
import imgui.type.ImInt
import imgui.type.ImString
import java.awt.Desktop
import java.io.File
import com.pafoid.skate.engine.assets.project.AssetFolder

/**
 * Prefab picker: every [PrefabCatalog] entry as a thumbnail tile, grouped by [PrefabCategory]. Click (or the
 * context menu) spawns at the origin, dragging onto the viewport spawns at the drop point. Obstacles use the
 * surface chosen in the Material combo when they offer it (rails stay metal).
 */
class PrefabsTab(
    private val engine: Engine,
    stringManager: StringManager,
) : AssetBrowserTab(engine.assetsManager, stringManager) {

    private val thumbnailCache: ThumbnailCache by lazy { ThumbnailCache(engine.renderer.renderResources.renderers.thumbnail) }
    private val surfaces = MaterialType.entries
    private val surfaceIndex = ImInt(0)
    private val thumbnails = BudgetedThumbnails<Int>(perFrame = 1)
    private val modelTickets = HashMap<String, AssetTicket<`3dModel`>>()
    private val textureTickets = HashMap<String, AssetTicket<Texture>>()

    /** The prefab catalog is built in, not a folder on disk: no Show folder, and no empty-space menu. */
    override val folder: File? get() = null

    override fun imgui(label: String, searchText: ImString) {
        refreshOnProjectChange()
        thumbnails.beginFrame()
        content(label) { renderCatalog(searchText) }
    }

    private fun renderCatalog(searchText: ImString) {
        val names = surfaces.map { it.displayName }.toTypedArray()
        ImGui.setNextItemWidth(180f)
        ImGui.combo(stringManager.label("lbl.material"), surfaceIndex, names, names.size)

        // EDT-69: the `.prefab` files of the project's Prefabs type are listed after the built-in catalog.
        val files = this.entries.filter { it.name.contains(searchText.get(), ignoreCase = true) }
        val matching = PrefabCategory.entries.sumOf { c -> PrefabCatalog.inCategory(c).count { displayName(it).contains(searchText.get(), ignoreCase = true) } }
        val total = PrefabCategory.entries.sumOf { PrefabCatalog.inCategory(it).size } + this.entries.size
        if (renderEmptyState(total, matching + files.size, searchText)) return

        PrefabCategory.entries.forEach { category ->
            val entries = PrefabCatalog.inCategory(category).filter {
                displayName(it).contains(searchText.get(), ignoreCase = true)
            }
            if (entries.isEmpty()) return@forEach
            val header = "${iconOf(category)} ${stringManager.getString("lbl.prefabs.${category.name.lowercase()}")}"
            if (ImGui.collapsingHeader("$header###prefabs_${category.name}", ImGuiTreeNodeFlags.DefaultOpen)) {
                renderGrid(category, entries)
            }
        }
        renderProjectPrefabs(files)
    }

    /** The project's own prefab files (Assets/Prefabs or anywhere else under Assets/). */
    private fun renderProjectPrefabs(files: List<BrowserEntry>) {
        if (files.isEmpty()) return
        val header = "${Icons.FOLDER} ${stringManager.getString("lbl.asset_browser.project_prefabs")}"
        if (!ImGui.collapsingHeader("$header###prefabs_project_files", ImGuiTreeNodeFlags.DefaultOpen)) return
        val numColumns = 1.coerceAtLeast((ImGui.getContentRegionAvailX() / ASSET_BROWSER_ITEM_WIDTH).toInt())
        if (ImGui.beginTable("##prefab_files", numColumns, ImGuiTableFlags.SizingFixedFit)) {
            files.forEach { entry ->
                ImGui.tableNextColumn()
                fileTiles.renderFileItem(entry)
                EngineBadges.render(stringManager, entry)
            }
            ImGui.endTable()
        }
    }

    private fun iconOf(category: PrefabCategory) = when (category) {
        PrefabCategory.PLAYER -> Icons.CUBE
        PrefabCategory.GENERIC -> Icons.STAR
        else -> Icons.GEAR
    }

    private fun displayName(entry: PrefabEntry) = stringManager.getString(entry.type.nameKey)

    private fun renderGrid(category: PrefabCategory, entries: List<PrefabEntry>) {
        val numColumns = 1.coerceAtLeast((ImGui.getContentRegionAvailX() / ASSET_BROWSER_ITEM_WIDTH).toInt())
        ImGui.pushID("Prefabs${category.name}")
        if (ImGui.beginTable("PrefabTable", numColumns, ImGuiTableFlags.SizingFixedFit)) {
            entries.forEach { entry ->
                ImGui.tableNextColumn()
                renderPrefabItem(entry)
            }
            ImGui.endTable()
        }
        ImGui.popID()
    }

    private fun renderPrefabItem(entry: PrefabEntry) {
        val size = 80f
        val name = displayName(entry)
        val data = PrefabData(entry.type, PrefabCatalog.materialFor(entry.type, surfaces[surfaceIndex.get()]))
        ImGui.beginGroup()

        val texId = thumbnailTexId(entry, data.material)

        ImGui.pushID(entry.type.name)
        val clicked = if (texId != null) {
            ImGui.imageButton("PrefabItem", texId.toLong(), size, size, 0f, 1f, 1f, 0f)
        } else {
            ImGui.button(iconOf(entry.category), size, size) // placeholder while the model loads (AST-23)
        }
        if (clicked) {
            spawnPrefab(data)
        }

        if (ImGui.beginPopupContextItem(contextPopupId("prefab"))) {
            if (stringManager.tipped(ImGui.menuItem("${Icons.PLUS} ${stringManager.getString("context.asset_browser.spawn_in_scene")}"), "context.asset_browser.spawn_in_scene")) {
                spawnPrefab(data)
            }
            ImGui.separator()
            if (stringManager.tipped(ImGui.menuItem("${Icons.FOLDER} ${stringManager.getString("context.asset_browser.show_in_folder")}"), "context.asset_browser.show_in_folder")) {
                File(entry.modelPath).absoluteFile.parentFile?.let { Desktop.getDesktop().open(it) }
            }
            ImGui.separator()
            if (stringManager.tipped(ImGui.menuItem("${Icons.INFO} ${stringManager.getString("context.asset_browser.properties")}"), "context.asset_browser.properties")) {
                engine.logger.logEditor("Properties: $name, Type: ${entry.type}, Material: ${data.material?.displayName}")
            }
            ImGui.endPopup()
        }

        if (ImGui.beginDragDropSource()) {
            ImGui.setDragDropPayload(PrefabData.PAYLOAD, data)
            texId?.let { ImGui.image(it.toLong(), size * 1.2f, size * 1.2f, 0f, 1f, 1f, 0f) }
            ImGui.text(name)
            data.material?.let {
                ImGui.textColored(0.7f, 0.7f, 0.7f, 1f, "${stringManager.getString("lbl.material")}: ${it.displayName}")
            }
            ImGui.endDragDropSource()
        }

        ImGui.popID()

        ImGui.textWrapped(name)
        ImGui.endGroup()
    }

    /**
     * Thumbnail of [entry] drawn with [surface], the texture the spawned prefab gets (AST-13). The model and texture
     * load asynchronously (worker decode, main-thread upload); the render waits for both and runs once per frame at
     * most (AST-23). Null until then.
     */
    private fun thumbnailTexId(entry: PrefabEntry, surface: MaterialType?): Int? {
        val key = PrefabThumbnailMaterial.cacheKey(entry, surface)
        val model = modelTickets.getOrPut(entry.modelPath) { assetsManager.requestModel(entry.modelPath) }
        val texturePath = surface?.let { PrefabThumbnailMaterial.texturePath(it, assetsManager.paths.engineDefaults) }
        val texture = texturePath?.let { path -> textureTickets.getOrPut(path) { assetsManager.requestTexture(path) } }
        return thumbnails.get(
            key,
            ready = { model.state !== AssetState.Loading && texture?.state !== AssetState.Loading },
            render = {
                val textured = PrefabThumbnailMaterial.applyTexture(model.get() ?: `3dModel`(entry.modelPath), texture?.takeIf { it.isReady }?.get())
                thumbnailCache.getThumbnail(key, textured)
            },
        )
    }

    private fun spawnPrefab(data: PrefabData) {
        engine.eventSystem.publish(ViewportAction.SpawnPrefab(data.type, material = data.material))
    }

    /** Tiles of the project's prefab files: the same as every other file tab. */
    private val fileTiles = FileListTab(AssetFolder.PREFABS, engine.assetsManager, stringManager)
}
