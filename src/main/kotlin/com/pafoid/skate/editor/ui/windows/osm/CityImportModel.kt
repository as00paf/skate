package com.pafoid.skate.editor.ui.windows.osm

import com.pafoid.skate.editor.assetimport.osm.CityBuilder
import com.pafoid.skate.editor.assetimport.osm.CityGenerator
import com.pafoid.skate.editor.assetimport.osm.CityOptions
import com.pafoid.skate.editor.assetimport.osm.CityRequest
import com.pafoid.skate.editor.assetimport.osm.CityResult
import com.pafoid.skate.editor.assetimport.osm.CityStats
import com.pafoid.skate.editor.assetimport.osm.GeoBox
import com.pafoid.skate.editor.assetimport.osm.OsmData
import com.pafoid.skate.editor.assetimport.osm.OsmLink
import com.pafoid.skate.editor.assetimport.osm.OsmParser
import com.pafoid.skate.editor.assetimport.osm.OsmSample
import com.pafoid.skate.editor.assetstore.CancelToken
import com.pafoid.skate.editor.assetstore.StoreCancelledException
import com.pafoid.skate.editor.imgui.map.AreaSelection
import com.pafoid.skate.editor.imgui.map.MapOverlay
import com.pafoid.skate.editor.imgui.map.MapView
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import java.io.File

/** A message for the dialog: a string key and its arguments; [error] shows it as a warning. */
data class CityMessage(val key: String, val args: List<Any> = emptyList(), val error: Boolean = false)

/**
 * The City from OpenStreetMap dialog without ImGui (AST-17 §3, EDT-71): where the map looks ([view]), the picked area
 * ([selection]), the place search, Fetch (Overpass, on a worker, cancellable) with its counts and map overlay, the
 * generation options, and Generate, which writes the city ([CityGenerator]) on a worker and hands the result to
 * [onGenerated] on the main thread (the handler adds it to the scene as one undoable command). Also: the engine's
 * bundled sample, which needs no network, and regenerating cities built for another physics backend (Q-N4).
 */
class CityImportModel(
    private val fetchSnapshot: (GeoBox, CancelToken) -> String,
    private val searchPlaces: (String, CancelToken) -> List<PlaceHit>,
    private val canSearch: () -> Boolean,
    private val generator: () -> CityGenerator?,
    private val backend: () -> PhysicsBackend,
    private val readSample: (OsmSample) -> String?,
    private val io: (() -> Unit) -> Unit,
    private val main: (() -> Unit) -> Unit,
    private val onGenerated: (CityResult) -> Unit,
) {
    enum class State { IDLE, SEARCHING, FETCHING, FETCHED, GENERATING }

    val view = MapView()
    val selection = AreaSelection()

    var state = State.IDLE
        private set
    var message: CityMessage? = null
        private set
    var places: List<PlaceHit> = emptyList()
        private set

    /** The place name used for the city's files and title; set by a search pick or the sample, editable. */
    var name: String = ""

    var options = CityOptions()
        private set

    /** What Fetch got: the snapshot text, its data, the area it covers, the counts and the overlay. */
    var snapshot: String? = null
        private set
    var data: OsmData? = null
        private set
    var fetchedBox: GeoBox? = null
        private set
    var stats: CityStats? = null
        private set
    var overlay: MapOverlay? = null
        private set

    /**
     * The generated city's snapshot opened from the Asset Browser (EDT-153), with the name it was saved under. While
     * the area and name are unchanged, Generate rebuilds that city with the chosen options instead of making a new one.
     */
    var opened: File? = null
        private set
    private var openedName: String = ""
    var sample: OsmSample? = null
        private set

    /** Cities whose colliders do not match the project's physics backend (built before a backend change). */
    var outdated: List<File> = emptyList()
        private set

    private var cancel: CancelToken? = null

    val isBusy: Boolean get() = state == State.SEARCHING || state == State.FETCHING || state == State.GENERATING

    /** The project uses the Simple backend: the dialog shows that colliders are boxes (answer 4, Q-N1). */
    val usesSimpleBackend: Boolean get() = backend() == PhysicsBackend.SIMPLE

    /** True while the fetched data is still that of the picked area. */
    val fetchMatchesSelection: Boolean get() = fetchedBox != null && fetchedBox == selection.box

    fun canFetch(): Boolean = !isBusy && selection.box != null
    fun canGenerate(): Boolean = !isBusy && state == State.FETCHED && fetchMatchesSelection && generator() != null

    // ------------------------------------------------------------------ where

    /** "Go": a pasted link or "lat, lon" centres the map (and picks a 500 m area when none is picked). False if unreadable. */
    fun go(text: String, width: Double, height: Double): Boolean {
        val location = OsmLink.parse(text)
        if (location == null) {
            message = CityMessage("city.msg.where_invalid", error = true)
            return false
        }
        view.centerOn(location.point, location.zoom?.toDouble() ?: DEFAULT_GO_ZOOM)
        if (selection.box == null) selection.set(GeoBox.square(location.point, DEFAULT_SIDE))
        selectionChanged()
        message = null
        return true
    }

    /** Puts a [sideMetres] square around the map centre (the size presets). */
    fun preset(sideMetres: Double, width: Double, height: Double) {
        selection.set(GeoBox.square(view.center, sideMetres))
        selection.box?.let { view.fitBounds(it, width, height) }
        selectionChanged()
    }

    fun search(query: String) {
        if (query.isBlank() || isBusy) return
        if (!canSearch()) { message = CityMessage("city.msg.search_wait"); return }
        val token = CancelToken().also { cancel = it }
        state = State.SEARCHING
        message = null
        io {
            val outcome = runCatching { searchPlaces(query, token) }
            main {
                if (cancel === token) cancel = null
                state = if (fetchedBox != null) State.FETCHED else State.IDLE
                outcome.onSuccess {
                    places = it
                    message = if (it.isEmpty()) CityMessage("city.msg.search_none") else null
                }.onFailure { e ->
                    if (e !is StoreCancelledException) message = CityMessage("city.msg.search_failed", listOf(e.message ?: e.javaClass.simpleName), error = true)
                }
            }
        }
    }

    /** A search hit picked: the map shows it, and the area is its box (or a 500 m square for a point-like place). */
    fun pick(hit: PlaceHit, width: Double, height: Double) {
        val box = hit.box?.takeIf { it.areaKm2 >= MIN_PICK_KM2 } ?: GeoBox.square(hit.point, DEFAULT_SIDE)
        selection.set(box)
        selection.box?.let { view.fitBounds(it, width, height) }
        name = hit.name.substringBefore(',').trim()
        places = emptyList()
        selectionChanged()
    }

    /** The selection moved or resized: fetched data for another area no longer applies. */
    fun selectionChanged() {
        if (state == State.FETCHED && !fetchMatchesSelection) {
            state = State.IDLE
            message = CityMessage("city.msg.refetch")
        }
        if (sample != null && selection.box != sample?.box) sample = null
    }

    // ------------------------------------------------------------------ fetch

    fun fetch() {
        val box = selection.box ?: return
        if (isBusy) return
        val token = CancelToken().also { cancel = it }
        state = State.FETCHING
        message = CityMessage("city.msg.fetching")
        sample = null
        opened = null
        io {
            val outcome = runCatching { fetchSnapshot(box, token).let { it to OsmParser.parse(it) } }
            main {
                if (cancel === token) cancel = null
                outcome.onSuccess { (text, parsed) -> fetched(box, text, parsed) }
                    .onFailure { e ->
                        state = State.IDLE
                        message = if (e is StoreCancelledException || token.isCancelled) CityMessage("city.msg.cancelled")
                        else CityMessage("city.msg.fetch_failed", listOf(e.message ?: e.javaClass.simpleName), error = true)
                    }
            }
        }
    }

    /** Loads the engine's bundled snapshot [sample] as if it had been fetched: no network. */
    fun useSample(sample: OsmSample, width: Double, height: Double) {
        if (isBusy) return
        val text = readSample(sample)
        if (text == null) {
            message = CityMessage("city.msg.sample_missing", error = true)
            return
        }
        selection.set(sample.box)
        view.fitBounds(sample.box, width, height)
        name = sample.name
        fetched(sample.box, text, OsmParser.parse(text))
        this.sample = sample
        opened = null
    }

    /**
     * Opens a generated city's saved snapshot (Asset Browser, EDT-153): its area, name and last options, with the data
     * as if fetched, offline. False (with a message) when the file or its `.meta` area cannot be read.
     */
    fun openSnapshot(file: File, width: Double, height: Double): Boolean {
        if (isBusy) return false
        val area = CityGenerator.savedArea(file)
        val text = runCatching { file.readText() }.getOrNull()
        val parsed = text?.let { runCatching { OsmParser.parse(it) }.getOrNull() }
        if (area == null || text == null || parsed == null) {
            message = CityMessage("city.msg.open_failed", listOf(file.name), error = true)
            return false
        }
        val (box, placeName) = area
        selection.set(box)
        view.fitBounds(box, width, height)
        name = placeName.orEmpty()
        generator()?.lastOptions(file)?.let { options = it }
        sample = null
        fetched(box, text, parsed)
        opened = file
        openedName = name
        message = CityMessage("city.msg.opened", listOf(file.name.removeSuffix(CityGenerator.SNAPSHOT_SUFFIX)))
        return true
    }

    /** True while Generate rebuilds the [opened] city (its area and name unchanged). */
    val rebuildsOpened: Boolean get() = opened != null && fetchedBox == selection.box && name.trim() == openedName.trim()

    private fun fetched(box: GeoBox, text: String, parsed: OsmData) {
        snapshot = text
        data = parsed
        fetchedBox = box
        state = State.FETCHED
        recount()
        message = stats?.let { CityMessage("city.msg.fetched", listOf(it.buildings, it.roads, it.surfaces)) }
    }

    /** Cancels the search, fetch or generation in progress. */
    fun cancel() {
        cancel?.cancel()
    }

    fun setOptions(next: CityOptions) {
        if (next == options) return
        options = next
        recount()
    }

    /** Counts for the current data and options (§4.5), and the overlay with its chunk grid. */
    private fun recount() {
        val d = data ?: return
        val box = fetchedBox ?: return
        stats = runCatching { CityBuilder(d, box, options).stats() }.getOrNull()
        overlay = MapOverlay.of(d, box, options.chunkSize)
    }

    // ------------------------------------------------------------------ generate

    fun generate() {
        if (!canGenerate()) return
        val gen = generator() ?: return
        val box = fetchedBox ?: return
        val text = snapshot ?: return
        val chosen = options
        val physics = backend()
        val fromSample = sample?.takeIf { it.box == box }
        val placeName = name.trim().ifBlank { null }
        val rebuild = opened?.takeIf { rebuildsOpened }
        state = State.GENERATING
        message = CityMessage("city.msg.generating")
        if (rebuild != null) return regenerateOn(gen, rebuild, chosen, physics)
        io {
            val outcome = runCatching {
                if (fromSample != null) gen.generateSample(fromSample, physics, chosen)
                else gen.generate(CityRequest(box, placeName, chosen), text, physics)
            }
            main {
                state = State.FETCHED
                outcome.onSuccess { result ->
                    message = CityMessage("city.msg.generated", listOf(result.prefab.id, result.chunks.size))
                    onGenerated(result)
                    refreshOutdated()
                }.onFailure { e -> message = CityMessage("city.msg.generate_failed", listOf(e.message ?: e.javaClass.simpleName), error = true) }
            }
        }
    }

    fun refreshOutdated() {
        outdated = runCatching { generator()?.outdatedCities(backend()) }.getOrNull().orEmpty()
    }

    /** Rebuilds [snapshotFile]'s city from its snapshot for the current backend (offline). */
    fun regenerate(snapshotFile: File) {
        val gen = generator() ?: return
        if (isBusy) return
        state = State.GENERATING
        message = CityMessage("city.msg.generating")
        regenerateOn(gen, snapshotFile, null, backend())
    }

    /** Rebuilds [snapshotFile]'s city on a worker; [chosen] null keeps the options it was last built with. */
    private fun regenerateOn(gen: CityGenerator, snapshotFile: File, chosen: CityOptions?, physics: PhysicsBackend) {
        io {
            val outcome = runCatching { gen.regenerate(snapshotFile, chosen, physics) }
            main {
                state = if (fetchedBox != null) State.FETCHED else State.IDLE
                outcome.onSuccess { message = CityMessage("city.msg.regenerated", listOf(it.prefab.id)) }
                    .onFailure { e -> message = CityMessage("city.msg.generate_failed", listOf(e.message ?: e.javaClass.simpleName), error = true) }
                refreshOutdated()
            }
        }
    }

    companion object {
        const val DEFAULT_SIDE = 500.0
        const val DEFAULT_GO_ZOOM = 16.0

        /** The size presets, in metres. */
        val PRESETS = listOf(250.0, 500.0, 1000.0, 2000.0)

        /** A picked place smaller than this (a building, a statue) gets a 500 m area around it instead. */
        const val MIN_PICK_KM2 = 0.01
    }
}
