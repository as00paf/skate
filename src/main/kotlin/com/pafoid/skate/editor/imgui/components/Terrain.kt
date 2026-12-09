package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.events.TerrainAction
import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.EditorModal
import com.pafoid.skate.editor.imgui.FooterButton
import com.pafoid.skate.editor.terrain.TerrainInspectorEdits
import com.pafoid.skate.editor.terrain.TerrainPins
import com.pafoid.skate.editor.terrain.TerrainRanges
import com.pafoid.skate.editor.terrain.TerrainTool
import com.pafoid.skate.editor.terrain.TerrainToolState
import com.pafoid.skate.editor.terrain.TrailOverlay
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.terrain.TerrainAssets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.systems.TerrainStreamingSystem
import com.pafoid.skate.engine.ecs.systems.estimateChunkBytes
import com.pafoid.skate.engine.terrain.streaming.TerrainStreamingSettings
import com.pafoid.skate.engine.render.terrain.SurfaceDebugView
import com.pafoid.skate.engine.render.terrain.TerrainDebug
import com.pafoid.skate.engine.terrain.StampFootprint
import com.pafoid.skate.engine.terrain.StampMode
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.TerrainStamp
import imgui.ImGui
import imgui.flag.ImGuiDir
import imgui.type.ImInt

/**
 * Terrain inspector (EDT-92): the terrain's settings (reflected, undone by the inspector tracker), a note when the
 * sample spacing is capped, presets and reroll, then the recipe, material layers, biomes and climate
 * ([TerrainSettingsInspector], REN-51), the terrain asset, the sculpt / paint / stamp tools and the stamp list.
 * Stamp edits and asset creation go through [TerrainAction] to undoable commands; the rest is written into the
 * component and undone by the inspector edit tracker.
 */
fun TerrainComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    val state = TerrainToolState.shared
    if (state.terrain !== this) {
        state.terrain = this
        state.selectedStamp = -1
        TerrainStampDraft.clear()
    }

    reflectedImgui(engine, skip = SKIPPED_FIELDS)
    if (spacingCapped()) {
        MImGui.wrappedText(strings.getString("component.TerrainComponent.spacingCapped", effectiveSpacing()))
        Tooltips.show(strings, "component.TerrainComponent.spacingCapped.tooltip")
    }
    // EDT-163 (REN-29 §15.2): a streamed terrain wants a 4 km draw distance, as the ocean does
    if (isStreamed()) drawDistanceNote(engine, engine.sceneManager.currentScene)
    memoryNote(engine)
    presetRow(engine)
    MImGui.sameLineIfFits(MImGui.buttonWidth(strings.label("component.TerrainComponent.reroll")))
    if (strings.tipped(MImGui.fitButton(strings.label("component.TerrainComponent.reroll")), "component.TerrainComponent.reroll")) {
        // EDT-95 (REN-28 §5.1): edited chunks keep their heights on the new ground, so warn and offer to discard them
        if (runtime.hasEdits) TerrainRerollModal.of(engine).ask(this) else reroll()
    }
    TerrainRerollModal.of(engine).render()

    val settings = TerrainSettingsInspector(engine)
    settings.recipeSection(this)
    settings.layersSection(this)
    settings.biomesSection(this)
    settings.climateSection(this)
    if (sectionHeader(strings, "component.TerrainComponent.asset")) assetSection(engine)
    if (ImGui.collapsingHeader(strings.label("component.TerrainComponent.section.tools"))) {
        toolsSection(strings, state)
        trailsRows(engine)
    }
    if (sectionHeader(strings, "component.TerrainComponent.stamps")) stampsSection(engine, state)
}

/**
 * EDT-95 (REN-28 §15.4, §15.7): on a streamed terrain, says when the detail radius was reduced to fit the memory
 * budget and how many edited chunks are kept loaded until the terrain is saved, with a Save button.
 */
private fun TerrainComponent.memoryNote(engine: Engine) {
    val strings = engine.stringManager
    val system = engine.systemManager.getSystem<TerrainStreamingSystem>()
    val layout = runtime.layout ?: return
    val bytesPerChunk = runtime.chunks.firstOrNull()?.approxBytes() ?: estimateChunkBytes(layout.chunkQuads)
    val note = TerrainPins.note(
        runtime, system?.rings ?: TerrainStreamingSettings.rings, system?.cpuBudgetBytes ?: DEFAULT_TERRAIN_BUDGET, bytesPerChunk,
    ) ?: return
    if (note.detailReduced) {
        MImGui.wrappedText(strings.getString("component.TerrainComponent.detailReduced", note.requestedDetail, note.fittedDetail, note.budgetBytes / MB))
        Tooltips.show(strings, "component.TerrainComponent.detailReduced.tooltip")
    }
    if (note.suggestSave) {
        MImGui.wrappedText(strings.getString("component.TerrainComponent.pinned", note.pinnedChunks, note.pinnedBytes.toFloat() / MB))
        Tooltips.show(strings, "component.TerrainComponent.pinned.tooltip")
        if (asset.isNotBlank() && strings.tipped(MImGui.fitButton(strings.label("component.TerrainComponent.pinned.save")), "component.TerrainComponent.pinned.save")) {
            engine.eventSystem.publish(TerrainAction.SaveAsset(this))
        }
    }
}

private const val MB = 1024L * 1024L

/** TerrainStreamingSystem's default CPU budget, when the system is not running. */
private const val DEFAULT_TERRAIN_BUDGET = 256L * 1024L * 1024L

/**
 * EDT-95: the warning before rerolling a terrain with sculpted or painted chunks (REN-28 §5.1). Keep rerolls and keeps
 * the edits (seams at their borders); Discard drops them, saved records included, and regenerates everything.
 */
internal class TerrainRerollModal(private val engine: Engine) : EditorModal(engine.stringManager) {
    override val titleKey = "dialog.terrain_reroll.title"
    var terrain: TerrainComponent? = null
        private set

    fun ask(target: TerrainComponent) {
        terrain = target
        open()
    }

    override fun content() {
        ImGui.pushTextWrapPos(ImGui.getCursorPosX() + 420f)
        ImGui.textWrapped(strings.getString("dialog.terrain_reroll.message"))
        ImGui.popTextWrapPos()
    }

    override fun buttons(): List<FooterButton> = listOf(
        FooterButton("dialog.terrain_reroll.discard", FooterButton.Role.SECONDARY) { choose(discard = true) },
        FooterButton("btn.cancel", FooterButton.Role.CANCEL) { terrain = null },
        FooterButton("dialog.terrain_reroll.keep", FooterButton.Role.PRIMARY) { choose(discard = false) },
    )

    private fun choose(discard: Boolean) {
        terrain?.let { engine.eventSystem.publish(TerrainAction.Reroll(it, discardEdits = discard)) }
        terrain = null
    }

    companion object {
        private var shared: TerrainRerollModal? = null

        fun of(engine: Engine): TerrainRerollModal =
            shared?.takeIf { it.engine === engine } ?: TerrainRerollModal(engine).also { shared = it }
    }
}

private fun sectionHeader(strings: StringManager, labelKey: String): Boolean {
    val open = TerrainSettingsInspector.fittedHeader(strings.getString(labelKey), labelKey)
    Tooltips.showIfPresent(strings, labelKey + Tooltips.SUFFIX)
    return open
}

/** Fields the terrain inspector draws itself (the reflected inspector has no widget for them). */
private val SKIPPED_FIELDS = setOf("asset", "biomeSource", "recipe", "stamps", "layers", "biomes", "climate")

/** Preset combo selection, per editor session (not saved). */
private val presetIndex = ImInt(TerrainPreset.ISLAND.ordinal)

private fun TerrainComponent.presetRow(engine: Engine) {
    val strings = engine.stringManager
    val names = TerrainPreset.entries.map { EnumLabels.of(strings, it) }.toTypedArray()
    MImGui.field(strings.getString("component.TerrainComponent.preset"), "component.TerrainComponent.preset") {
        ImGui.combo("##preset", presetIndex, names, names.size)
    }
    Tooltips.show(strings, "component.TerrainComponent.preset.tooltip")
    // Apply goes under the dropdown: side by side they overflowed a narrow dock (EDT-92 review)
    if (strings.tipped(MImGui.fitButton(strings.label("component.TerrainComponent.applyPreset")), "component.TerrainComponent.applyPreset")) {
        engine.eventSystem.publish(TerrainAction.ApplyPreset(this, TerrainPreset.entries[presetIndex.get()]))
    }
}

private fun TerrainComponent.assetSection(engine: Engine) {
    val strings = engine.stringManager
    // The GUID is set by Create (or the first brush stroke) and kept by the scene; it is not typed by hand.
    if (asset.isBlank()) {
        MImGui.wrappedText(strings.getString("component.TerrainComponent.asset.none"))
        if (strings.tipped(MImGui.fitButton(strings.label("component.TerrainComponent.asset.create")), "component.TerrainComponent.asset.create")) {
            engine.eventSystem.publish(TerrainAction.CreateAsset(this))
        }
    } else {
        val name = runCatching { TerrainAssets.source.folder(asset)?.name }.getOrNull() ?: asset
        MImGui.wrappedText(strings.getString("component.TerrainComponent.asset.linked", name))
        Tooltips.show(strings, "component.TerrainComponent.asset.linked.tooltip")
    }
}

/** The tools in the order of the radio row; NONE gives the viewport back to the usual gizmos. */
private val TOOLS = listOf(TerrainTool.NONE, TerrainTool.RAISE, TerrainTool.LOWER, TerrainTool.SMOOTH, TerrainTool.FLATTEN, TerrainTool.NOISE, TerrainTool.RAMP, TerrainTool.PAINT_BIOME, TerrainTool.STAMP)

fun toolKey(tool: TerrainTool): String = "component.TerrainComponent.tool.${tool.name.lowercase()}"

private fun TerrainComponent.toolsSection(strings: StringManager, state: TerrainToolState) {
    // Radio buttons flow onto as many lines as the dock needs (EDT-92 review: four per line overflowed)
    TOOLS.forEachIndexed { index, tool ->
        val label = strings.label(toolKey(tool))
        if (index > 0) MImGui.sameLineIfFits(radioWidth(label))
        if (toolRadio(strings, label, toolKey(tool), state.tool == tool)) state.tool = tool
    }
    if (state.tool.sculpt || state.tool == TerrainTool.PAINT_BIOME) {
        val radius = floatArrayOf(state.radius)
        MImGui.field(strings.getString("component.TerrainComponent.brush.radius"), "component.TerrainComponent.brush.radius") {
            if (ImGui.dragFloat("##radius", radius, 0.1f, TerrainToolState.MIN_RADIUS, TerrainToolState.MAX_RADIUS)) state.radius = radius[0]
        }
        Tooltips.show(strings, "component.TerrainComponent.brush.radius.tooltip")
    }
    if (state.tool.sculpt) {
        val strength = floatArrayOf(state.strength)
        MImGui.field(strings.getString("component.TerrainComponent.brush.strength"), "component.TerrainComponent.brush.strength") {
            if (ImGui.dragFloat("##strength", strength, 0.05f, TerrainToolState.MIN_STRENGTH, TerrainToolState.MAX_STRENGTH)) state.strength = strength[0]
        }
        Tooltips.show(strings, "component.TerrainComponent.brush.strength.tooltip")
    }
    if (state.tool == TerrainTool.NOISE) {
        val scale = floatArrayOf(state.noiseScale)
        MImGui.field(strings.getString("component.TerrainComponent.brush.noiseScale"), "component.TerrainComponent.brush.noiseScale") {
            if (ImGui.dragFloat("##noiseScale", scale, 0.1f, TerrainToolState.MIN_NOISE_SCALE, TerrainToolState.MAX_NOISE_SCALE)) state.noiseScale = scale[0]
        }
        Tooltips.show(strings, "component.TerrainComponent.brush.noiseScale.tooltip")
    }
    if (state.tool == TerrainTool.PAINT_BIOME) {
        val names = biomes.map { it.name }.toTypedArray()
        if (names.isEmpty()) {
            MImGui.wrappedText(strings.getString("component.TerrainComponent.brush.noBiomes"))
        } else {
            val index = ImInt(state.biome.coerceIn(0, names.size - 1))
            MImGui.field(strings.getString("component.TerrainComponent.brush.biome"), "component.TerrainComponent.brush.biome") {
                if (ImGui.combo("##biome", index, names, names.size)) state.biome = index.get()
            }
            Tooltips.show(strings, "component.TerrainComponent.brush.biome.tooltip")
        }
    }
    if (state.tool != TerrainTool.NONE) {
        MImGui.wrappedText(strings.getString(if (state.tool == TerrainTool.STAMP) "component.TerrainComponent.tool.hint.stamp" else "component.TerrainComponent.tool.hint.brush"))
    }
    if (MImGui.checkbox(strings.getString("component.TerrainComponent.showBiomes"), TerrainDebug.showBiomes, "component.TerrainComponent.showBiomes")) {
        TerrainDebug.showBiomes = !TerrainDebug.showBiomes
    }
    Tooltips.show(strings, "component.TerrainComponent.showBiomes.tooltip")
    if (MImGui.checkbox(strings.getString("component.TerrainComponent.showSurfaces"), SurfaceDebugView.enabled, "component.TerrainComponent.showSurfaces")) {
        SurfaceDebugView.enabled = !SurfaceDebugView.enabled
    }
    Tooltips.show(strings, "component.TerrainComponent.showSurfaces.tooltip")
}

/**
 * Trails (EDT-150, REN-44 §8): the deformation overlay toggle, how many trail tiles the terrain holds, and Clear Trails
 * (undoable, through [TerrainAction.ClearTrails]).
 */
private fun TerrainComponent.trailsRows(engine: Engine) {
    val strings = engine.stringManager
    if (MImGui.checkbox(strings.getString("component.TerrainComponent.showTrails"), TrailOverlay.enabled, "component.TerrainComponent.showTrails")) {
        TrailOverlay.enabled = !TrailOverlay.enabled
    }
    Tooltips.show(strings, "component.TerrainComponent.showTrails.tooltip")
    val trails = runtime.trails
    MImGui.wrappedText(strings.getString("component.TerrainComponent.trails.count", trails.tileCount, trails.bytes / (1024f * 1024f)))
    Tooltips.show(strings, "component.TerrainComponent.trails.count.tooltip")
    ImGui.beginDisabled(trails.tileCount == 0)
    if (strings.tipped(MImGui.fitButton(strings.label("component.TerrainComponent.clearTrails")), "component.TerrainComponent.clearTrails")) {
        engine.eventSystem.publish(TerrainAction.ClearTrails(this))
    }
    ImGui.endDisabled()
}

/**
 * A tool radio button; when even a line of its own is too narrow for its label (French at 150 %), the circle is drawn
 * alone and the label follows as wrapped text that also selects the tool.
 */
private fun toolRadio(strings: StringManager, label: String, key: String, active: Boolean): Boolean {
    if (radioWidth(label) <= ImGui.getContentRegionAvailX()) return strings.tipped(ImGui.radioButton(label, active), key)
    var clicked = strings.tipped(ImGui.radioButton("##$key", active), key)
    ImGui.sameLine()
    MImGui.wrappedText(label.substringBefore("##"))
    if (ImGui.isItemClicked()) clicked = true
    Tooltips.show(strings, Tooltips.keyFor(key))
    return clicked
}

/** Width of a radio button labelled [label]: the circle, the inner spacing and the visible text. */
private fun radioWidth(label: String): Float =
    ImGui.getFrameHeight() + ImGui.getStyle().itemInnerSpacingX + ImGui.calcTextSize(label, true).x

/** A stamp being edited in the inspector: committed as one command when its widget is released (EDT-92 §4). */
internal object TerrainStampDraft {
    var terrain: TerrainComponent? = null
    var index = -1
    var stamp: TerrainStamp? = null

    fun of(terrain: TerrainComponent, index: Int, current: TerrainStamp): TerrainStamp =
        stamp?.takeIf { this.terrain === terrain && this.index == index } ?: current

    fun set(terrain: TerrainComponent, index: Int, value: TerrainStamp) {
        this.terrain = terrain; this.index = index; stamp = value
    }

    fun clear() { terrain = null; index = -1; stamp = null }
}

private fun TerrainComponent.stampsSection(engine: Engine, state: TerrainToolState) {
    val strings = engine.stringManager
    val events = engine.eventSystem
    if (state.selectedStamp !in stamps.indices) state.selectedStamp = -1
    stamps.forEachIndexed { i, s ->
        val text = strings.getString("component.TerrainComponent.stamp.row", i + 1, EnumLabels.of(strings, s.mode), EnumLabels.of(strings, s.footprint))
        // Full width, not the label's: a long row must not widen a narrow dock
        if (ImGui.selectable("$text##terrain_stamp_$i", state.selectedStamp == i, 0, ImGui.getContentRegionAvailX(), 0f)) {
            state.selectedStamp = i
            TerrainStampDraft.clear()
        }
    }
    if (strings.tipped(MImGui.fitButton(strings.label("component.TerrainComponent.stamp.add")), "component.TerrainComponent.stamp.add")) {
        val y = runtime.heightField?.heightAt(0f, 0f) ?: 0f
        events.publish(TerrainAction.SetStamps(this, stamps + TerrainStamp(y = y)))
        state.selectedStamp = stamps.size
    }
    val selected = stamps.getOrNull(state.selectedStamp) ?: return
    stampMoveButtons(engine, state)
    MImGui.sameLineIfFits(MImGui.buttonWidth(strings.label("component.TerrainComponent.stamp.remove")))
    if (strings.tipped(MImGui.fitButton(strings.label("component.TerrainComponent.stamp.remove")), "component.TerrainComponent.stamp.remove")) {
        events.publish(TerrainAction.SetStamps(this, stamps.filterIndexed { i, _ -> i != state.selectedStamp }))
        state.selectedStamp = -1
        TerrainStampDraft.clear()
        return
    }

    val index = state.selectedStamp
    var draft = TerrainStampDraft.of(this, index, selected)
    var commit = false
    fun enumCombo(key: String, values: Array<out Enum<*>>, current: Enum<*>, pick: (Int) -> TerrainStamp) {
        val names = values.map { EnumLabels.of(strings, it) }.toTypedArray()
        val i = ImInt(current.ordinal)
        MImGui.field(strings.getString(key), key) {
            if (ImGui.combo("##value", i, names, names.size)) { draft = pick(i.get()); commit = true }
        }
        Tooltips.show(strings, "$key.tooltip")
    }
    fun floatField(key: String, value: Float, speed: Float, apply: (Float) -> TerrainStamp) {
        val v = floatArrayOf(value)
        MImGui.field(strings.getString(key), key) {
            if (ImGui.dragFloat("##value", v, speed)) draft = apply(v[0])
        }
        Tooltips.show(strings, "$key.tooltip")
        if (ImGui.isItemDeactivatedAfterEdit()) commit = true
    }
    enumCombo("component.TerrainComponent.stamp.footprint", StampFootprint.entries.toTypedArray(), draft.footprint) { draft.copy(footprint = StampFootprint.entries[it]) }
    enumCombo("component.TerrainComponent.stamp.mode", StampMode.entries.toTypedArray(), draft.mode) { draft.copy(mode = StampMode.entries[it]) }
    floatField("component.TerrainComponent.stamp.x", draft.x, 0.1f) { draft.copy(x = it) }
    floatField("component.TerrainComponent.stamp.y", draft.y, 0.05f) { draft.copy(y = it) }
    floatField("component.TerrainComponent.stamp.z", draft.z, 0.1f) { draft.copy(z = it) }
    floatField("component.TerrainComponent.stamp.yaw", draft.yaw, 0.5f) { draft.copy(yaw = it) }
    if (draft.footprint == StampFootprint.CIRCLE) {
        floatField("component.TerrainComponent.stamp.radius", draft.radius, 0.05f) { draft.copy(radius = it.coerceAtLeast(0.25f)) }
    } else {
        floatField("component.TerrainComponent.stamp.width", draft.width, 0.1f) { draft.copy(width = it.coerceAtLeast(0.5f)) }
        floatField("component.TerrainComponent.stamp.depth", draft.depth, 0.1f) { draft.copy(depth = it.coerceAtLeast(0.5f)) }
    }
    floatField("component.TerrainComponent.stamp.falloff", draft.falloff, 0.05f) { draft.copy(falloff = it.coerceAtLeast(0f)) }
    val priority = intArrayOf(draft.priority)
    MImGui.field(strings.getString("component.TerrainComponent.stamp.priority"), "component.TerrainComponent.stamp.priority") {
        if (MImGui.dragIntRanged("##value", priority, 0.1f, TerrainRanges.PRIORITY)) draft = draft.copy(priority = TerrainRanges.PRIORITY.clamp(priority[0]))
    }
    Tooltips.show(strings, "component.TerrainComponent.stamp.priority.tooltip")
    if (ImGui.isItemDeactivatedAfterEdit()) commit = true
    if (draft.footprint == StampFootprint.PREFAB) {
        MImGui.field(strings.getString("component.TerrainComponent.stamp.prefabGuid"), "component.TerrainComponent.stamp.prefabGuid") {
            AssetRefPicker.combo(engine, "terrain.stamp.prefabGuid", draft.prefabGuid.ifEmpty { null }, AssetFolder.PREFABS) {
                draft = draft.copy(prefabGuid = it.orEmpty()); commit = true
            }
            AssetRefPicker.dropTarget(AssetFolder.PREFABS) { draft = draft.copy(prefabGuid = it); commit = true }
        }
        Tooltips.show(strings, "component.TerrainComponent.stamp.prefabGuid.tooltip")
        if (draft.prefabGuid.isNotEmpty()) MImGui.wrappedText(draft.prefabGuid)
    }

    if (commit) {
        TerrainStampDraft.clear()
        if (draft != selected) events.publish(TerrainAction.SetStamps(this, stamps.toMutableList().also { it[index] = draft }))
    } else if (draft != selected) {
        TerrainStampDraft.set(this, index, draft)
    }
}

/** Moves the selected stamp up or down the list (list order breaks priority ties: a later stamp wins). */
private fun TerrainComponent.stampMoveButtons(engine: Engine, state: TerrainToolState) {
    val strings = engine.stringManager
    val i = state.selectedStamp
    MImGui.sameLineIfFits(ImGui.getFrameHeight())
    if (ImGui.arrowButton("##stampUp", ImGuiDir.Up) && i > 0) moveStamp(engine, state, i, i - 1)
    Tooltips.showIfPresent(strings, "inspector.list.up.tooltip")
    MImGui.sameLineIfFits(ImGui.getFrameHeight())
    if (ImGui.arrowButton("##stampDown", ImGuiDir.Down) && i < stamps.size - 1) moveStamp(engine, state, i, i + 1)
    Tooltips.showIfPresent(strings, "inspector.list.down.tooltip")
}

private fun TerrainComponent.moveStamp(engine: Engine, state: TerrainToolState, from: Int, to: Int) {
    engine.eventSystem.publish(TerrainAction.SetStamps(this, TerrainInspectorEdits.swap(stamps, from, to)))
    state.selectedStamp = to
    TerrainStampDraft.clear()
}
