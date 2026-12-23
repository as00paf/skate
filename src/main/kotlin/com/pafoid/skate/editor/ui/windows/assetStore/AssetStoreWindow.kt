package com.pafoid.skate.editor.ui.windows.assetStore

import com.pafoid.skate.editor.assetstore.AssetStoreImports
import com.pafoid.skate.editor.assetstore.AssetStoreRegistry
import com.pafoid.skate.editor.assetstore.AssetStoreService
import com.pafoid.skate.editor.assetstore.JdkStoreHttp
import com.pafoid.skate.editor.assetstore.LicenseBadge
import com.pafoid.skate.editor.assetstore.LicenseFilter
import com.pafoid.skate.editor.assetstore.StoreAssetDetails
import com.pafoid.skate.editor.assetstore.StoreAssetKind
import com.pafoid.skate.editor.assetstore.StoreAssetSummary
import com.pafoid.skate.editor.assetstore.StoreHttp
import com.pafoid.skate.editor.assetstore.StoreJobs
import com.pafoid.skate.editor.assetstore.StoreVariant
import com.pafoid.skate.editor.assetstore.convert.BlenderUsdConverter
import com.pafoid.skate.editor.assetstore.convert.StoreBlender
import com.pafoid.skate.editor.assetstore.providers.ambientcg.AmbientCgProvider
import com.pafoid.skate.editor.assetstore.providers.catalog.CatalogPackProvider
import com.pafoid.skate.editor.assetstore.providers.fontsource.FontsourceProvider
import com.pafoid.skate.editor.assetstore.providers.polyhaven.PolyHavenProvider
import com.pafoid.skate.editor.assetstore.providers.simready.SimReadyProvider
import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.events.AssetStoreEvent
import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.ImGuiIds
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.tools.external.JdkProcessRunner
import com.pafoid.skate.engine.core.Engine
import imgui.ImGui
import imgui.flag.ImGuiInputTextFlags
import imgui.flag.ImGuiTableFlags
import imgui.type.ImString
import java.awt.Desktop
import java.net.URI
import kotlin.math.max

/**
 * Window > Asset Store: search free asset libraries, preview, read the license, import into the project's type folders
 * (`Assets/Models/<item>/`, `Assets/Textures/<item>/`, `Assets/Materials/`, `Assets/Fonts/`).
 */
class AssetStoreWindow(
    private val engine: Engine,
    private val projectManager: ProjectManager,
    private val picker: PackFilePicker = TinyPackFilePicker(engine.stringManager),
    private val blenderPath: () -> String? = { null },
) : EditorWindow(NAME) {
    private val strings = engine.stringManager

    private val service: AssetStoreService by lazy {
        val http = JdkStoreHttp()
        val jobs = object : StoreJobs {
            override fun io(block: () -> Unit) {
                engine.jobSystem.runIO { block() }
            }

            override fun main(block: () -> Unit) {
                engine.jobSystem.runOnMain { block() }
            }
        }
        AssetStoreService(
            storeRegistry(http, usdConverter()),
            http, jobs, { request -> AssetStoreImports.active?.import(request) },
            projectDir = { projectManager.getProjectDirectory()?.absoluteFile },
        ).also {
            it.tr = ::storeMessage
            it.refreshLedger()
        }
    }

    @Suppress("SpreadOperator")
    private fun storeMessage(key: String, args: List<Any>): String = strings.getString(key, *args.toTypedArray())

    private fun usdConverter(): BlenderUsdConverter {
        val runner = JdkProcessRunner()
        val blender = StoreBlender(runner, blenderPath)
        val script by lazy { BlenderUsdConverter.extractScript() }
        return BlenderUsdConverter(runner, blender::best, { script })
    }

    private val searchText = ImString(128)
    private var variantIndex = 0
    private var started = false
    private var attributionShown = false

    /** Thumbnails on the GPU: at most [THUMBNAIL_TEXTURES], freed on eviction, window close and project change. */
    private val textures = ThumbnailTextures(
        THUMBNAIL_TEXTURES,
        load = { path -> engine.assetsManager.getTexture(path).texId.toLong() },
        unload = { path -> engine.assetsManager.unloadTexture(path) },
    )

    init {
        val events = engine.eventSystem
        events.subscribe<AssetStoreEvent.ImportFinished> { event -> if (started) service.onImportFinished(event) }
        // Undo/redo of an import, and project switches, change the ledger the Attribution tab shows.
        events.subscribe<AssetStoreEvent.LedgerChanged> { if (started) service.refreshLedger() }
        events.subscribe<FileSystemEvent.FileSystemChangedEvent> { if (started) service.refreshLedger() }
        events.subscribe<ProjectEvent.Opened> { if (started) projectChanged() }
        events.subscribe<ProjectEvent.Closed> { if (started) projectChanged() }
    }

    private fun projectChanged() {
        service.refreshLedger()
        textures.clear()
    }

    override fun onClosed() {
        textures.clear()
    }

    override val icon = Icons.CLOUD
    override val relatedWindows = listOf("window.asset_browser", "window.project")

    override fun imgui() {
        if (beginWindow(strings)) {
            header(strings)
            content()
        }
        ImGui.end()
    }

    private fun content() {
        if (!projectManager.hasProject()) {
            EmptyState.render(strings, Icons.FOLDER, "assetstore.empty.no_project")
            return
        }
        if (!started) {
            started = true
            service.search(service.query)
        }
        toolbar()
        status()
        if (ImGui.beginTabBar("##assetstore_tabs")) {
            if (tab("assetstore.tab.browse")) {
                browse()
                ImGui.endTabItem()
            }
            if (tab("assetstore.tab.attribution")) {
                // Reload on opening the tab: deletes and their undo change the ledger without an event.
                if (!attributionShown) service.refreshLedger()
                attributionShown = true
                attribution()
                ImGui.endTabItem()
            } else {
                attributionShown = false
            }
            ImGui.endTabBar()
        }
    }

    private fun tab(key: String): Boolean {
        val open = ImGui.beginTabItem(strings.label(key))
        UiProbe.item(key, strings.getString(key), value = if (open) "selected" else null)
        return open
    }

    private fun toolbar() {
        val provider = service.provider
        val kind = service.query.kind
        ImGui.setNextItemWidth(140f)
        choice("assetstore.kind", service.kinds, kind, { strings.getString(kindKey(it)) }, service::selectKind)
        ImGui.sameLine()
        val sources = service.providersFor(kind)
        ImGui.setNextItemWidth(160f)
        choice("assetstore.provider", sources, provider, { strings.getString(it.displayNameKey) }) {
            service.selectProvider(it.id)
        }
        ImGui.sameLine()
        val filter = service.query.licenseFilter
        ImGui.setNextItemWidth(180f)
        choice("assetstore.license", LicenseFilter.entries, filter, { strings.getString(it.key) }) {
            service.search(service.query.copy(licenseFilter = it))
        }
        ImGui.setNextItemWidth(max(120f, ImGui.getContentRegionAvailX() - 110f))
        val enter = ImGui.inputTextWithHint("##assetstore_search", strings.getString("assetstore.search.hint"), searchText, ImGuiInputTextFlags.EnterReturnsTrue)
        UiProbe.item("assetstore.search.hint", strings.getString("assetstore.search.hint"), value = searchText.get())
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("assetstore.search", "${Icons.SEARCH} ")), "assetstore.search") || enter) {
            service.search(service.query.copy(text = searchText.get()))
        }
        provider.poweredByKey?.let { ImGui.textDisabled(strings.getString(it)) }
        if (provider.manualDownload) {
            ImGui.sameLine()
            if (service.download != null) ImGui.beginDisabled()
            if (strings.tipped(ImGui.smallButton(strings.label("assetstore.pack.import_any", "${Icons.IMPORT_FILE} ")), "assetstore.pack.import_any")) {
                picker.pick(strings.getString("assetstore.pack.dialog_title"))?.let { service.importPack(null, it) }
            }
            if (service.download != null) ImGui.endDisabled()
        }
    }

    private fun <T> choice(
        labelKey: String,
        options: List<T>,
        current: T,
        name: (T) -> String,
        onPick: (T) -> Unit,
    ) {
        MImGui.combo(labelKey, strings.label(labelKey), name(current)) {
            options.forEach { option -> if (MImGui.comboItem(name(option), option == current)) onPick(option) }
        }
    }

    private fun status() {
        service.download?.let { dl ->
            val label = if (dl.converting) "assetstore.status.converting" else "assetstore.status.downloading"
            ImGui.progressBar(if (dl.converting) 1f else dl.fraction, max(100f, ImGui.getContentRegionAvailX() - 110f), 0f, strings.getString(label, dl.title))
            ImGui.sameLine()
            if (strings.tipped(ImGui.button(strings.label("assetstore.cancel")), "assetstore.cancel")) service.cancelDownload()
        }
        service.downloadError?.let { ImGui.textColored(1f, 0.4f, 0.4f, 1f, strings.getString("assetstore.status.download_failed", it)) }
        service.lastImport?.let { last ->
            if (last.success) ImGui.textColored(0.4f, 0.9f, 0.4f, 1f, strings.getString("assetstore.status.imported", last.title))
            else ImGui.textColored(1f, 0.4f, 0.4f, 1f, strings.getString("assetstore.status.import_failed", last.title, last.reason ?: ""))
        }
        service.importWarnings.forEach { ImGui.textColored(1f, 0.75f, 0.3f, 1f, strings.getString("assetstore.status.warning", it)) }
    }

    private fun browse() {
        val detailsWidth = 320f
        val gridWidth = max(150f, ImGui.getContentRegionAvailX() - detailsWidth - ImGui.getStyle().itemSpacingX)
        ImGui.beginChild("##assetstore_grid", gridWidth, 0f, false)
        grid()
        ImGui.endChild()
        ImGui.sameLine()
        ImGui.beginChild("##assetstore_details", 0f, 0f, true)
        detailsPane()
        ImGui.endChild()
    }

    private fun grid() {
        service.searchError?.let { ImGui.textColored(1f, 0.4f, 0.4f, 1f, strings.getString("assetstore.status.search_failed", it)) }
        val items = service.results
        if (items.isEmpty()) {
            if (service.searching) ImGui.textDisabled(strings.getString("assetstore.status.searching"))
            else if (service.searchError == null) EmptyState.render(strings, Icons.SEARCH, "empty.search", "empty.search.hint")
            return
        }
        val columns = max(1, (ImGui.getContentRegionAvailX() / TILE).toInt())
        if (ImGui.beginTable("##assetstore_table", columns, ImGuiTableFlags.SizingFixedFit)) {
            items.forEach { item ->
                ImGui.tableNextColumn()
                tile(item)
            }
            ImGui.endTable()
        }
        if (service.nextCursor != null) {
            if (strings.tipped(ImGui.button(strings.label("assetstore.load_more")), "assetstore.load_more")) service.loadMore()
        }
        service.total?.let { ImGui.textDisabled(strings.getString("assetstore.status.results", items.size, it)) }
    }

    private fun tile(item: StoreAssetSummary) {
        val size = TILE - 16f
        ImGui.pushID(item.ref.sourceId)
        ImGui.beginGroup()
        val thumb = service.thumbnail(item.thumbnailUrl)
        // Data label (the item title) as tooltip; a placeholder icon until the thumbnail is cached.
        val clicked = if (thumb != null) {
            ImGui.imageButton("##thumb", textures.texId(thumb.path), size, size, 0f, 0f, 1f, 1f)
        } else {
            val placeholder = if (item.kind == StoreAssetKind.FONT) Icons.FILE_FONT else ""
            ImGui.button("$placeholder##thumb", size, size)
        }
        UiProbe.item(null, item.title)
        Tooltips.always(item.title)
        if (clicked) {
            variantIndex = 0
            service.select(item)
        }
        badge(item.license?.badge)
        ImGui.sameLine()
        ImGui.textWrapped(item.title)
        ImGui.endGroup()
        ImGui.popID()
    }

    private fun detailsPane() {
        val selected = service.selected ?: run {
            ImGui.textWrapped(strings.getString("assetstore.details.none"))
            return
        }
        ImGui.text(selected.title)
        if (service.detailsLoading) {
            ImGui.textDisabled(strings.getString("assetstore.status.loading"))
            return
        }
        service.detailsError?.let {
            ImGui.textColored(1f, 0.4f, 0.4f, 1f, strings.getString("assetstore.status.details_failed", it))
            return
        }
        val details = service.details ?: return
        service.thumbnail(selected.thumbnailUrl)?.let { thumb ->
            val w = ImGui.getContentRegionAvailX()
            ImGui.image(textures.texId(thumb.path), w, w, 0f, 0f, 1f, 1f)
        }
        if (details.authors.isNotEmpty()) ImGui.textWrapped(strings.getString("assetstore.details.authors", details.authors.joinToString { it.name }))
        licenseBlock(details)
        details.description?.let {
            ImGui.separator()
            ImGui.textWrapped(it)
        }
        ImGui.separator()
        importBlock(details)
        if (strings.tipped(ImGui.button(strings.label("assetstore.open_website", "${Icons.EXTERNAL_LINK} ")), "assetstore.open_website")) {
            browse(details.sourceUrl)
        }
    }

    private fun licenseBlock(details: StoreAssetDetails) {
        val license = details.license
        badge(license.badge)
        ImGui.sameLine()
        ImGui.text(license.name)
        ImGui.textWrapped(strings.getString(license.badge.key + ".hint"))
        if (license.url.isNotEmpty()) {
            if (strings.tipped(ImGui.smallButton(strings.label("assetstore.license.open", "${Icons.LINK} ")), "assetstore.license.open")) browse(license.url)
        }
        if (!license.derivatives) ImGui.textColored(1f, 0.75f, 0.3f, 1f, strings.getString("assetstore.license.nd_warning"))
    }

    private fun importBlock(details: StoreAssetDetails) {
        val variants = details.variants
        if (variants.isEmpty()) {
            ImGui.textDisabled(strings.getString("assetstore.details.no_variants"))
            return
        }
        variantIndex = variantIndex.coerceIn(0, variants.lastIndex)
        val manual = service.registry.get(details.summary.ref.providerId)?.manualDownload == true
        if (!manual) {
            ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() * 0.6f)
            choice("assetstore.variant", variants.indices.toList(), variantIndex, { variantLabel(variants[it]) }) {
                variantIndex = it
            }
        }
        details.blocker?.let { ImGui.textColored(1f, 0.75f, 0.3f, 1f, strings.getString("assetstore.details.blocked", it)) }
        val busy = service.download != null || !details.license.isKnown || details.blocker != null
        if (busy) ImGui.beginDisabled()
        if (manual) {
            ImGui.textWrapped(strings.getString("assetstore.pack.manual_hint"))
            if (strings.tipped(ImGui.button(strings.label("assetstore.pack.import", "${Icons.IMPORT_FILE} ")), "assetstore.pack.import")) {
                picker.pick(strings.getString("assetstore.pack.dialog_title"))?.let { service.importPack(details, it) }
            }
        } else if (strings.tipped(ImGui.button(strings.label("assetstore.import", "${Icons.IMPORT_FILE} ")), "assetstore.import")) {
            service.import(details, variants[variantIndex])
        }
        if (busy) ImGui.endDisabled()
    }

    private fun attribution() {
        val entries = service.ledger.entries
        if (entries.isEmpty()) {
            EmptyState.render(strings, Icons.INFO, "assetstore.attribution.empty")
            return
        }
        if (ImGui.beginTable("##assetstore_ledger", 4, ImGuiTableFlags.Borders or ImGuiTableFlags.RowBg or ImGuiTableFlags.Resizable)) {
            ImGui.tableSetupColumn(ImGuiIds.stable(strings.getString("assetstore.attribution.title"), "assetstore.attribution.title"))
            ImGui.tableSetupColumn(ImGuiIds.stable(strings.getString("assetstore.attribution.provider"), "assetstore.attribution.provider"))
            ImGui.tableSetupColumn(ImGuiIds.stable(strings.getString("assetstore.attribution.license"), "assetstore.attribution.license"))
            ImGui.tableSetupColumn(ImGuiIds.stable(strings.getString("assetstore.attribution.authors"), "assetstore.attribution.authors"))
            ImGui.tableHeadersRow()
            entries.forEach { e ->
                ImGui.tableNextRow()
                ImGui.tableNextColumn(); ImGui.text(e.title)
                ImGui.tableNextColumn(); ImGui.text(e.provider)
                ImGui.tableNextColumn(); ImGui.text(e.license.spdx)
                ImGui.tableNextColumn(); ImGui.text(e.authors.joinToString { it.name })
            }
            ImGui.endTable()
        }
    }

    private fun badge(badge: LicenseBadge?) {
        val (r, g, b) = when (badge) {
            LicenseBadge.FREE -> Triple(0.35f, 0.8f, 0.4f)
            LicenseBadge.ATTRIBUTION -> Triple(0.4f, 0.65f, 1f)
            LicenseBadge.CONDITIONS -> Triple(1f, 0.75f, 0.3f)
            LicenseBadge.RESTRICTED, null -> Triple(1f, 0.4f, 0.4f)
        }
        ImGui.textColored(r, g, b, 1f, Icons.STAR)
        Tooltips.text(strings.getString((badge ?: LicenseBadge.RESTRICTED).key))
    }

    private fun browse(url: String) {
        runCatching { Desktop.getDesktop().browse(URI(url)) }
            .onFailure { engine.logger.logEditor("Cannot open browser for $url: ${it.message}") }
    }

    private fun kindKey(kind: StoreAssetKind) = "assetstore.kind." + kind.name.lowercase()
}

internal fun storeRegistry(http: StoreHttp, usdConverter: BlenderUsdConverter) = AssetStoreRegistry(
    listOf(
        PolyHavenProvider(http),
        AmbientCgProvider(http),
        catalogPacks("kenney"),
        catalogPacks("quaternius"),
        SimReadyProvider(http, usdConverter),
        FontsourceProvider(http),
    ),
)

private fun catalogPacks(id: String) = CatalogPackProvider.load(
    "/assetstore/$id.catalog.json",
    "assetstore.provider.$id",
    "assetstore.provider.$id.powered_by",
)

internal fun variantLabel(variant: StoreVariant): String {
    val name = variant.resolution ?: variant.id
    return variant.sizeBytes?.let { "$name (%.1f MB)".format(it / BYTES_PER_MB) } ?: name
}

private const val NAME = "window.asset_store"
private const val TILE = 128f
private const val BYTES_PER_MB = 1_048_576.0
private const val THUMBNAIL_TEXTURES = 96
