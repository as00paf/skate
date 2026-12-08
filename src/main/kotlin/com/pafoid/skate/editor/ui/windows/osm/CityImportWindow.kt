package com.pafoid.skate.editor.ui.windows.osm

import com.pafoid.skate.editor.assetimport.osm.CityGenerator
import com.pafoid.skate.editor.assetimport.osm.GeoBox
import com.pafoid.skate.editor.assetimport.osm.OsmSamples
import com.pafoid.skate.editor.assetimport.osm.SimplifyLevel
import com.pafoid.skate.editor.assetimport.osm.map.OsmMapServices
import com.pafoid.skate.editor.assetimport.osm.map.TileSource
import com.pafoid.skate.editor.events.CityImportAction
import com.pafoid.skate.editor.imgui.EditorDialog
import com.pafoid.skate.editor.imgui.FooterButton
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.map.MapTileTextures
import com.pafoid.skate.editor.imgui.map.MapTileUpload
import com.pafoid.skate.editor.imgui.map.MapWidget
import com.pafoid.skate.editor.imgui.map.TilePixels
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.render.rhi.RhiTexture
import imgui.ImGui
import imgui.flag.ImGuiInputTextFlags
import imgui.type.ImString
import java.awt.Desktop
import java.io.File
import java.net.URI

/**
 * File › Import › City from OpenStreetMap… (AST-17 §3, EDT-71): pick an area (link or coordinates, place search, the
 * embedded map, size presets, or the bundled sample), Fetch it, choose what to generate, then Generate: the city is
 * written into the project and an instance is added to the open scene (one undo step). The logic is in
 * [CityImportModel]; this draws it.
 */
class CityImportWindow(
    engine: Engine,
    private val projectManager: ProjectManager,
    private val services: OsmMapServices,
) : EditorDialog(NAME, engine.stringManager, 860f, 820f) {
    override val icon: String = Icons.IMPORT_FILE
    override val relatedWindows = listOf("window.asset_browser", "window.editor_settings")

    private val strings = engine.stringManager
    private val jobs = engine.jobSystem
    private val search = NominatimSearch(services.http)

    val model = CityImportModel(
        fetchSnapshot = { box, cancel -> services.overpass().fetch(box, cancel) },
        searchPlaces = { q, cancel -> search.search(q, strings.locale, cancel) },
        canSearch = search::canSearch,
        generator = {
            projectManager.getProjectDirectory()?.takeIf { projectManager.hasProject() }?.let { CityGenerator(it.absoluteFile, engine.serializer) }
        },
        backend = { projectManager.currentProject?.physicsBackend ?: PhysicsBackend.BULLET },
        readSample = { sample -> EngineDefaultResolver().resolve(sample.reference)?.takeIf(File::isFile)?.readText() },
        io = { block -> jobs.runIO { block() } },
        main = { block -> jobs.runOnMain { block() } },
        onGenerated = { result -> engine.eventSystem.publish(CityImportAction.AddToScene(result)) },
    )

    private val tiles = MapTileTextures<TilePixels, RhiTexture>(
        load = { key, cancel -> services.image(key, cancel)?.let(MapTileUpload::pixels) },
        upload = MapTileUpload::upload,
        release = { it.close() },
        discard = { it.free() },
        io = { block -> jobs.runIO { block() } },
        main = { block -> jobs.runOnMain { block() } },
    )
    private val widget = MapWidget(model.view, model.selection, tiles)

    private val where = ImString("", 512)
    private val query = ImString("", 256)
    private val cityName = ImString("", 128)
    private var sourceSeen: String? = null
    private var mapW = 600.0
    private var mapH = 360.0

    /** Cities to regenerate are listed once per opening (a backend change happens while the dialog is closed). */
    private var outdatedChecked = false

    /** A city's snapshot to open, from the Asset Browser (EDT-153); opened on the next frame, when the map has its size. */
    private var pendingOpen: File? = null

    init {
        engine.eventSystem.subscribe<CityImportAction.Open> { pendingOpen = it.snapshot }
    }

    override fun onClosed() {
        model.cancel()
        tiles.clear()
        outdatedChecked = false
    }

    override fun footerButtons(): List<FooterButton> = listOf(
        FooterButton("btn.close", FooterButton.Role.CANCEL) { model.cancel() },
        FooterButton("btn.city.generate", FooterButton.Role.PRIMARY, enabled = model.canGenerate(), closes = false) {
            model.name = cityName.get()
            model.generate()
        },
    )

    override fun content() {
        // A new tile source (Editor Settings) draws different tiles: drop the old textures
        val attribution = runCatching { services.attribution() }.getOrDefault(TileSource.OPENFREEMAP_ATTRIBUTION)
        if (attribution != sourceSeen) { tiles.clear(); sourceSeen = attribution }

        if (!outdatedChecked) { model.refreshOutdated(); outdatedChecked = true }
        pendingOpen?.let { file ->
            pendingOpen = null
            if (model.openSnapshot(file, mapW, mapH)) cityName.set(model.name)
        }
        if (!projectManager.hasProject()) MImGui.warningText(strings.getString("city.msg.no_project"))
        whereRow()
        searchRow()
        mapArea(attribution)
        areaRow()
        fetchRow()
        optionsRows()
        outdatedRows()
    }

    private fun whereRow() {
        ImGui.text(strings.getString("lbl.city.where"))
        ImGui.sameLine()
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() - MImGui.buttonWidth(strings.label("btn.city.go")) - ImGui.getStyle().itemSpacingX)
        val enter = ImGui.inputTextWithHint("##city_where", strings.getString("lbl.city.where.hint"), where, ImGuiInputTextFlags.EnterReturnsTrue)
        Tooltips.show(strings, "lbl.city.where.tooltip")
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("btn.city.go")), "btn.city.go") || enter) model.go(where.get(), mapW, mapH)
    }

    private fun searchRow() {
        val buttons = MImGui.buttonWidth(strings.label("btn.city.search")) + MImGui.buttonWidth(strings.label("btn.city.sample")) + 2 * ImGui.getStyle().itemSpacingX
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() - buttons)
        val enter = ImGui.inputTextWithHint("##city_search", strings.getString("lbl.city.search.hint"), query, ImGuiInputTextFlags.EnterReturnsTrue)
        Tooltips.show(strings, "lbl.city.search.tooltip")
        ImGui.sameLine()
        ImGui.beginDisabled(model.isBusy)
        if (strings.tipped(ImGui.button(strings.label("btn.city.search")), "btn.city.search") || enter) model.search(query.get())
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("btn.city.sample")), "btn.city.sample")) {
            model.useSample(OsmSamples.BARCELONA_MACBA, mapW, mapH)
            cityName.set(model.name)
        }
        ImGui.endDisabled()
        for ((i, hit) in model.places.withIndex()) {
            if (ImGui.selectable("${hit.name}##city_hit_$i")) {
                model.pick(hit, mapW, mapH)
                cityName.set(model.name)
            }
        }
    }

    private fun mapArea(attribution: String) {
        if (ImGui.checkbox(strings.label("lbl.city.select_area"), widget.selecting)) widget.selecting = !widget.selecting
        Tooltips.show(strings, "lbl.city.select_area.tooltip")
        val width = ImGui.getContentRegionAvailX().coerceAtLeast(200f)
        val height = (ImGui.getContentRegionAvailY() - BELOW_MAP).coerceIn(MIN_MAP_H, MAX_MAP_H)
        mapW = width.toDouble(); mapH = height.toDouble()
        val changed = widget.render(
            "##city_map", width, height, attribution,
            offline = services.tiles.isOffline, offlineText = strings.getString("city.msg.map_offline"),
            overlay = model.overlay.takeIf { model.fetchMatchesSelection },
            onAttribution = ::openCopyright,
        )
        if (changed) model.selectionChanged()
    }

    private fun areaRow() {
        val box = model.selection.box
        if (box == null) {
            MImGui.textDisabled(strings.getString("lbl.city.area_none"))
        } else {
            val (w, h) = box.sizeMetres
            ImGui.text(strings.getString("lbl.city.area", w.toLong(), h.toLong(), box.areaKm2, GeoBox.MAX_AREA_KM2))
        }
        ImGui.text(strings.getString("lbl.city.presets"))
        for (side in CityImportModel.PRESETS) {
            ImGui.sameLine()
            val text = if (side >= 1000) "${(side / 1000).toInt()} km" else "${side.toInt()} m"
            if (ImGui.button("$text##city_preset_${side.toInt()}")) model.preset(side, mapW, mapH)
            Tooltips.show(strings, "btn.city.preset.tooltip")
        }
    }

    private fun fetchRow() {
        ImGui.beginDisabled(!model.canFetch())
        if (strings.tipped(ImGui.button(strings.label("btn.city.fetch")), "btn.city.fetch")) model.fetch()
        ImGui.endDisabled()
        if (model.isBusy) {
            ImGui.sameLine()
            if (strings.tipped(ImGui.button(strings.label("btn.cancel")), "btn.city.cancel")) model.cancel()
        }
        model.message?.let { m ->
            ImGui.sameLine()
            val text = strings.getString(m.key, *m.args.toTypedArray())
            if (m.error) MImGui.warningText(text) else MImGui.wrappedText(text)
        }
    }

    private fun optionsRows() {
        ImGui.setNextItemWidth(260f)
        if (ImGui.inputText(strings.label("lbl.city.name"), cityName)) model.name = cityName.get()
        Tooltips.show(strings, "lbl.city.name.tooltip")
        model.opened?.let { file ->
            val city = file.name.removeSuffix(CityGenerator.SNAPSHOT_SUFFIX)
            MImGui.wrappedText(strings.getString(if (model.rebuildsOpened) "lbl.city.rebuilds" else "lbl.city.new_city", city))
        }

        var o = model.options
        ImGui.text(strings.getString("lbl.city.include"))
        Tooltips.show(strings, "lbl.city.include.tooltip")
        fun box(key: String, value: Boolean, set: (Boolean) -> Unit) {
            ImGui.sameLine()
            if (ImGui.checkbox(strings.label(key), value)) set(!value)
            Tooltips.show(strings, "$key.tooltip")
        }
        box("lbl.city.include.buildings", o.buildings) { o = o.copy(buildings = it) }
        box("lbl.city.include.roads", o.roads) { o = o.copy(roads = it) }
        box("lbl.city.include.surfaces", o.surfaces) { o = o.copy(surfaces = it) }
        box("lbl.city.include.ground", o.ground) { o = o.copy(ground = it) }

        ImGui.text(strings.getString("lbl.city.simplify"))
        Tooltips.show(strings, "lbl.city.simplify.tooltip")
        for (level in SimplifyLevel.entries) {
            ImGui.sameLine()
            val key = "lbl.city.simplify.${level.name.lowercase()}"
            if (ImGui.radioButton(strings.label(key), o.simplify == level)) o = o.copy(simplify = level)
        }

        ImGui.text(strings.getString("lbl.city.colliders"))
        Tooltips.show(strings, "lbl.city.colliders.tooltip")
        box("lbl.city.colliders.buildings", o.buildingColliders) { o = o.copy(buildingColliders = it) }
        box("lbl.city.colliders.ground", o.groundColliders) { o = o.copy(groundColliders = it) }
        model.setOptions(o)

        model.stats?.takeIf { model.fetchMatchesSelection }?.let { s ->
            MImGui.textDisabled(strings.getString("lbl.city.stats", s.chunks, s.triangles, s.boxes))
        }
        if (model.usesSimpleBackend) MImGui.warningText("${Icons.INFO} " + strings.getString("lbl.city.simple_note"))
        MImGui.textDisabled(strings.getString("lbl.city.attribution", CityGenerator.ATTRIBUTION))
    }

    private fun outdatedRows() {
        if (model.outdated.isEmpty()) return
        MImGui.warningText(strings.getString("lbl.city.outdated", model.outdated.size))
        Tooltips.show(strings, "lbl.city.outdated.tooltip")
        for (file in model.outdated) {
            ImGui.bulletText(file.name.removeSuffix(CityGenerator.SNAPSHOT_SUFFIX))
            ImGui.sameLine()
            ImGui.beginDisabled(model.isBusy)
            if (strings.tipped(ImGui.smallButton(strings.getString("btn.city.regenerate") + "##regen_${file.name}"), "btn.city.regenerate")) model.regenerate(file)
            ImGui.endDisabled()
        }
    }

    private fun openCopyright() {
        val url = if (services.attribution() == TileSource.OPENFREEMAP_ATTRIBUTION) TileSource.COPYRIGHT_URLS.last() else CityGenerator.OSM_COPYRIGHT_URL
        Thread({ runCatching { if (Desktop.isDesktopSupported()) Desktop.getDesktop().browse(URI(url)) } }, "city-copyright").apply {
            isDaemon = true
            start()
        }
    }

    companion object {
        const val NAME = "window.city_import"
        private const val MIN_MAP_H = 220f
        private const val MAX_MAP_H = 440f

        /** Room kept under the map for the rows that follow it. */
        private const val BELOW_MAP = 300f
    }
}
