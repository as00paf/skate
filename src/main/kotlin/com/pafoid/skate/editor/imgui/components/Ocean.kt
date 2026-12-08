package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.render.DrawDistance
import com.pafoid.skate.editor.events.OceanAction
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.ui.windows.assetBrowser.FileListTab
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.ShoreMask
import com.pafoid.skate.engine.ecs.components.WaterMaterials
import com.pafoid.skate.engine.environment.GerstnerWave
import com.pafoid.skate.engine.environment.OceanMask
import com.pafoid.skate.engine.environment.OceanRuntime
import com.pafoid.skate.engine.environment.WaterWaves
import imgui.ImGui
import imgui.flag.ImGuiCol
import kotlin.math.roundToInt

private const val KEY = "component.OceanComponent"
/** The wave rows and material names are the Water inspector's (EDT-90): same words, one translation. */
private const val WATER = "component.WaterComponent"
private val SEA_FIELDS = setOf("seaLevel", "shoreMask", "shoalingDepth", "quadSize", "receiveShadows")
private val WAVE_FIELDS = setOf("windDrivenWaves")
private val FLOW_FIELDS = setOf("current")
private val BUOYANCY_FIELDS = setOf("density", "linearDrag", "angularDrag")

/**
 * Ocean inspector (EDT-163, REN-29 §9 and task 21): the draw distance note, the sea fields with a preview of the shore
 * mask, the wave editor (as on Water), the current and a material picker, and buoyancy. Everything is written into
 * the component and recorded by the inspector edit tracker ([InspectorEditTracker.STRUCTURED]), so a wave drag, an
 * added or removed wave and a material pick are each one undo step. Only "Set 4 km" is an event.
 */
fun OceanComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    ImGui.pushID(System.identityHashCode(this))
    drawDistanceNote(engine, engine.sceneManager.currentScene)

    sectionHeader(strings.getString("$KEY.section.sea"))
    reflectedOnly(engine, SEA_FIELDS)
    OceanMaskPreview.render(engine, this, engine.sceneManager.currentScene)

    sectionHeader(strings.getString("$KEY.waves"))
    Tooltips.showIfPresent(strings, "$KEY.waves${Tooltips.SUFFIX}")
    reflectedOnly(engine, WAVE_FIELDS)
    freezeTime(engine)
    OceanWaveEdits.render(engine, waves)

    sectionHeader(strings.getString("$KEY.section.flow"))
    reflectedOnly(engine, FLOW_FIELDS)
    oceanMaterialPicker(engine)

    sectionHeader(strings.getString("$KEY.section.buoyancy"))
    reflectedOnly(engine, BUOYANCY_FIELDS)
    ImGui.popID()
}

/** The ocean's wave list, edited in place (EDT-163): at most [WaterWaves.MAX_WAVES], each a [GerstnerWave]. */
internal object OceanWaveEdits {
    /** A new ocean wave: a moderate swell, larger than the Water inspector's ripple. */
    fun newWave() = GerstnerWave(directionDeg = 30f, wavelength = 24f, amplitude = 0.25f, steepness = 0.3f)

    fun canAdd(waves: List<GerstnerWave>): Boolean = waves.size < WaterWaves.MAX_WAVES

    fun add(waves: MutableList<GerstnerWave>) {
        if (canAdd(waves)) waves += newWave()
    }

    fun remove(waves: MutableList<GerstnerWave>, index: Int) {
        if (index in waves.indices) waves.removeAt(index)
    }

    /** Edits for tests: called once per drawn wave with its index; it may change the wave in place. */
    internal var probe: ((Int, GerstnerWave) -> Unit)? = null

    fun render(engine: Engine, waves: MutableList<GerstnerWave>) {
        val strings = engine.stringManager
        var removeAt = -1
        waves.forEachIndexed { i, wave ->
            ImGui.pushID(i)
            MImGui.textDisabled(strings.getString("$WATER.wave.title", i + 1))
            MImGui.sameLineIfFits(ImGui.calcTextSize(Icons.TRASH).x + ImGui.getStyle().framePaddingX * 2f)
            if (strings.tipped(ImGui.smallButton(Icons.TRASH), "$WATER.wave.remove")) removeAt = i
            field(engine, "direction", wave.directionDeg, -180f, 180f, 1f) { wave.directionDeg = it }
            field(engine, "wavelength", wave.wavelength, MIN_WAVELENGTH, MAX_WAVELENGTH, 0.1f) { wave.wavelength = it }
            field(engine, "amplitude", wave.amplitude, 0f, MAX_AMPLITUDE, 0.01f) { wave.amplitude = it }
            field(engine, "steepness", wave.steepness, 0f, 1f, 0.01f) { wave.steepness = it }
            probe?.invoke(i, wave)
            ImGui.popID()
        }
        if (removeAt >= 0) remove(waves, removeAt)
        val full = !canAdd(waves)
        if (full) ImGui.beginDisabled()
        if (strings.tipped(MImGui.fitButton(strings.label("$WATER.wave.add", "${Icons.PLUS} ")), "$WATER.wave.add")) add(waves)
        if (full) ImGui.endDisabled()
    }

    private inline fun field(engine: Engine, name: String, value: Float, min: Float, max: Float, speed: Float, crossinline write: (Float) -> Unit) {
        val buffer = floatArrayOf(value)
        inspectorRow(engine.stringManager, "ocean.wave.$name", "$WATER.wave.$name") {
            if (ImGui.dragFloat("##ocean.wave.$name", buffer, speed, min, max)) write(buffer[0].coerceIn(min, max))
        }
    }

    const val MIN_WAVELENGTH = 0.05f
    const val MAX_WAVELENGTH = 400f
    const val MAX_AMPLITUDE = 10f
}

/** Material picks for tests: given the current material, returns the one to pick, or null to leave it. */
internal var oceanMaterialProbe: ((String) -> String?)? = null

/** The bundled water materials, or a water `.skmat` dropped from the Asset Browser (a pick writes [OceanComponent.material]). */
internal fun OceanComponent.oceanMaterialPicker(engine: Engine) {
    val strings = engine.stringManager
    val bundled = WaterMaterials.ALL
    val names = bundled.map { strings.getString("$WATER.material.${it.substringAfterLast('/').substringBefore(".skmat").removePrefix("water_")}") }
    val current = bundled.indexOf(material)
    val preview = if (current >= 0) names[current] else strings.getString("$WATER.material.custom", material.substringAfterLast('/'))
    inspectorRow(strings, "ocean.material", "$KEY.material") {
        if (ImGui.beginCombo("##ocean.material", preview)) {
            bundled.forEachIndexed { i, reference ->
                if (ImGui.selectable(names[i], i == current)) pickMaterial(reference)
            }
            ImGui.endCombo()
        }
        if (ImGui.beginDragDropTarget()) {
            ImGui.acceptDragDropPayload<String>(FileListTab.PAYLOAD)?.let { pickMaterial(it) }
            ImGui.endDragDropTarget()
        }
    }
    oceanMaterialProbe?.invoke(material)?.let { pickMaterial(it) }
    wrappedHint(strings.getString("$WATER.material.drop"))
}

/** Uses [reference] when it is a `.skmat` and differs; true when the material changed. */
internal fun OceanComponent.pickMaterial(reference: String): Boolean {
    if (!isWaterMaterialPath(reference) || reference == material) return false
    material = reference
    return true
}

/**
 * The draw distance (EDT-163, REN-29 §15.2): the scene camera's far plane, which ends the sea. At 4 km or more a
 * note; below, a warning and "Set 4 km"; without a camera, a hint. Shown on the ocean and on a streamed terrain.
 */
internal fun drawDistanceNote(engine: Engine, scene: GameObject?) {
    val strings = engine.stringManager
    val camera = DrawDistance.sceneCamera(scene)
    val far = DrawDistance.FAR_PLANE.roundToInt()
    when {
        camera == null -> wrappedHint("${Icons.INFO} ${strings.getString("$KEY.drawDistance.noCamera", far)}")
        camera.farPlane >= DrawDistance.FAR_PLANE ->
            wrappedHint("${Icons.INFO} ${strings.getString("$KEY.drawDistance.ok", camera.farPlane.roundToInt())}")
        else -> {
            ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.8f, 0f, 1f)
            ImGui.textWrapped("${Icons.WARNING} ${strings.getString("$KEY.drawDistance.low", camera.farPlane.roundToInt(), far)}")
            ImGui.popStyleColor()
            val label = strings.label("$KEY.drawDistance.raise")
            if (strings.tipped(MImGui.fitButton(label), "$KEY.drawDistance.raise")) {
                engine.eventSystem.publish(OceanAction.RaiseDrawDistance)
            }
        }
    }
}

/**
 * The shore mask preview (EDT-163, REN-29 §6.7): where the sea is, seen from above (X to the right, Z down), sea cells
 * shaded by depth, land and the inland basins the sea does not reach in sand. Shows why there is none when the mask is
 * off, there is no terrain, or it is still being built.
 */
internal object OceanMaskPreview {
    /** Cells per side, at most: the mask (8 m cells) is sampled down to this. */
    const val MAX_CELLS = 64
    /** Largest preview, in pixels. */
    const val MAX_SIZE = 220f

    enum class State { OFF, NO_TERRAIN, BUILDING, READY }

    fun state(ocean: OceanComponent, scene: GameObject?): State = when {
        ocean.shoreMask == ShoreMask.NONE -> State.OFF
        ocean.runtime.mask != null -> State.READY
        scene == null || OceanRuntime.findTerrain(scene) == null -> State.NO_TERRAIN
        else -> State.BUILDING
    }

    /** The preview cells, row by row (Z), [LAND] or the sea depth as 0 (at the shore) to 1 (the deepest cell). */
    fun cells(mask: OceanMask, n: Int = minOf(mask.side, MAX_CELLS)): FloatArray {
        val out = FloatArray(n * n)
        var deepest = 0f
        for (b in 0 until n) for (a in 0 until n) {
            val i = sample(a, n, mask.side); val j = sample(b, n, mask.side)
            out[b * n + a] = if (mask.isSeaCell(i, j)) mask.depthCell(i, j).coerceAtLeast(0f).also { deepest = maxOf(deepest, it) } else LAND
        }
        val scale = 1f / maxOf(deepest, 1f)
        for (k in out.indices) if (out[k] != LAND) out[k] = (out[k] * scale).coerceIn(0f, 1f)
        return out
    }

    /** The share of sea cells in the mask, 0..1. */
    fun seaFraction(mask: OceanMask): Float {
        var sea = 0
        for (j in 0 until mask.side) for (i in 0 until mask.side) if (mask.isSeaCell(i, j)) sea++
        return sea.toFloat() / (mask.side * mask.side)
    }

    const val LAND = -1f

    private fun sample(cell: Int, n: Int, side: Int): Int = (((cell + 0.5f) * side) / n).toInt().coerceIn(0, side - 1)

    // The last mask's cells, so a frame draws without resampling
    private var cachedMask: OceanMask? = null
    private var cachedCells = FloatArray(0)
    private var cachedSea = 0f

    fun render(engine: Engine, ocean: OceanComponent, scene: GameObject?) {
        val strings = engine.stringManager
        inspectorRow(strings, "ocean.maskPreview", "$KEY.maskPreview") {
            val mask = ocean.runtime.mask
            when (state(ocean, scene)) {
                State.OFF -> wrappedHint(strings.getString("$KEY.maskPreview.off"))
                State.NO_TERRAIN -> wrappedHint(strings.getString("$KEY.maskPreview.noTerrain"))
                State.BUILDING -> wrappedHint(strings.getString("$KEY.maskPreview.building"))
                State.READY -> if (mask != null) draw(engine, mask)
            }
        }
    }

    private fun draw(engine: Engine, mask: OceanMask) {
        if (cachedMask !== mask) {
            cachedCells = cells(mask)
            cachedSea = seaFraction(mask)
            cachedMask = mask
        }
        val n = kotlin.math.sqrt(cachedCells.size.toFloat()).roundToInt()
        val size = minOf(ImGui.getContentRegionAvailX(), MAX_SIZE).coerceAtLeast(16f)
        val cell = size / n
        val origin = ImGui.getCursorScreenPos()
        val draw = ImGui.getWindowDrawList()
        for (b in 0 until n) for (a in 0 until n) {
            val x = origin.x + a * cell; val y = origin.y + b * cell
            draw.addRectFilled(x, y, x + cell + 0.5f, y + cell + 0.5f, colour(cachedCells[b * n + a]))
        }
        ImGui.dummy(size, size)
        wrappedHint(engine.stringManager.getString("$KEY.maskPreview.caption", mask.size.roundToInt(), (cachedSea * 100f).roundToInt()))
    }

    /** Sand for land; shallow turquoise to deep blue for the sea. */
    private fun colour(value: Float): Int {
        if (value == LAND) return ImGui.colorConvertFloat4ToU32(0.76f, 0.70f, 0.50f, 1f)
        val t = value.coerceIn(0f, 1f)
        return ImGui.colorConvertFloat4ToU32(0.45f + (0.05f - 0.45f) * t, 0.80f + (0.20f - 0.80f) * t, 0.85f + (0.45f - 0.85f) * t, 1f)
    }
}
