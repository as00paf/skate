package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.InspectorLayout
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.FoliageLayer
import imgui.ImGui
import imgui.flag.ImGuiDir

/**
 * EDT-158: the edits of a Foliage patch's layers list. Pure; each writes the component's list in place, which the
 * inspector edit tracker records as one undoable edit (FoliageComponent is in `InspectorEditTracker.STRUCTURED`).
 */
object FoliageLayersEdits {
    fun canAdd(layers: List<FoliageLayer>): Boolean = layers.size < FoliageComponent.MAX_LAYERS

    /** Adds a built-in grass layer, unless the patch has [FoliageComponent.MAX_LAYERS] already. */
    fun add(layers: MutableList<FoliageLayer>): Boolean = canAdd(layers).also { if (it) layers += FoliageLayer() }

    fun remove(layers: MutableList<FoliageLayer>, index: Int) {
        if (index in layers.indices) layers.removeAt(index)
    }

    /** Swaps layer [index] with its neighbour [delta] (−1 up, +1 down); nothing past either end. */
    fun move(layers: MutableList<FoliageLayer>, index: Int, delta: Int) {
        val other = index + delta
        if (index in layers.indices && other in layers.indices) java.util.Collections.swap(layers, index, other)
    }

    /** Ranges of the layer's drags, so a drag never saves a value the placer would reject. */
    const val MAX_DENSITY = 100_000f
    const val MIN_SPACING = 0.05f
    const val MAX_SPACING = 100f
    const val MAX_SCALE = 100f

    /** Tests and the narrow-dock checks: every layer node drawn open. */
    internal var expandAll = false
}

/**
 * EDT-158: the Foliage inspector (REN-38 task 10b). The patch's own fields come from the reflected inspector; the
 * layers list is drawn here: each layer is a node with its `.skfoliage` picker (built-in grass and the project's files,
 * drop target) and its placement drags, which keep Scale Min ≤ Scale Max. Layers move up and down, are removed, and
 * are added up to [FoliageComponent.MAX_LAYERS]. Every edit is in place and undoable through the edit tracker.
 */
fun FoliageComponent.imgui(engine: Engine) {
    reflectedImgui(engine, skip = setOf("layers"))
    val strings = engine.stringManager
    ImGui.pushID("foliage.layers")
    sectionHeader("${strings.getString("component.FoliageComponent.layers")} (${layers.size}/${FoliageComponent.MAX_LAYERS})")
    Tooltips.showIfPresent(strings, "component.FoliageComponent.layers.tooltip")
    if (layers.isEmpty()) wrappedHint(strings.getString("component.FoliageComponent.layers.empty"))
    var op: (() -> Unit)? = null
    layers.forEachIndexed { i, layer ->
        ImGui.pushID(i)
        if (ImGui.arrowButton("##up", ImGuiDir.Up) && i > 0) op = { FoliageLayersEdits.move(layers, i, -1) }
        Tooltips.showIfPresent(strings, "inspector.list.up.tooltip")
        MImGui.sameLineIfFits(ImGui.getFrameHeight())
        if (ImGui.arrowButton("##down", ImGuiDir.Down) && i < layers.size - 1) op = { FoliageLayersEdits.move(layers, i, 1) }
        Tooltips.showIfPresent(strings, "inspector.list.down.tooltip")
        MImGui.sameLineIfFits(MImGui.buttonWidth("-"))
        if (strings.tippedWith(ImGui.button("-##remove"), "inspector.list.remove.tooltip")) op = { FoliageLayersEdits.remove(layers, i) }
        val title = "${i + 1}. ${FoliageTypePicker.displayName(engine, layer.foliageType, blankIsGrass = true)}"
        MImGui.sameLineIfFits(ImGui.getTreeNodeToLabelSpacing() + ImGui.getFontSize() * 4f)
        val room = ImGui.getContentRegionAvailX() - ImGui.getTreeNodeToLabelSpacing()
        if (FoliageLayersEdits.expandAll) ImGui.setNextItemOpen(true)
        if (ImGui.treeNode("${InspectorLayout.fit(title, room) { ImGui.calcTextSize(it).x }}###layer")) {
            layerFields(engine, layer)
            ImGui.treePop()
        }
        ImGui.popID()
    }
    op?.invoke()
    val canAdd = FoliageLayersEdits.canAdd(layers)
    ImGui.beginDisabled(!canAdd)
    val addKey = if (canAdd) "component.FoliageComponent.layers.add" else "component.FoliageComponent.layers.full"
    if (strings.tippedWith(MImGui.fitButton(strings.getString("component.FoliageComponent.layers.add") + "##add"), "$addKey.tooltip")) {
        FoliageLayersEdits.add(layers)
    }
    ImGui.endDisabled()
    ImGui.popID()
}

private fun layerFields(engine: Engine, layer: FoliageLayer) {
    val strings = engine.stringManager
    inspectorRow(strings, "foliageType", "component.FoliageLayer.foliageType") {
        FoliageTypePicker.combo(engine, "layer", layer.foliageType, allowNone = false) { layer.foliageType = it }
    }
    FoliageTypePicker.flag(engine, layer.foliageType)
    layer.densityPer100m2 = drag(engine, "densityPer100m2", layer.densityPer100m2, 0f, FoliageLayersEdits.MAX_DENSITY, 1f, "%.1f")
    layer.minSpacing = drag(engine, "minSpacing", layer.minSpacing, FoliageLayersEdits.MIN_SPACING, FoliageLayersEdits.MAX_SPACING, 0.01f, "%.2f")
    layer.scaleMin = drag(engine, "scaleMin", layer.scaleMin, 0.01f, layer.scaleMax, 0.01f, "%.2f")
    layer.scaleMax = drag(engine, "scaleMax", layer.scaleMax, layer.scaleMin, FoliageLayersEdits.MAX_SCALE, 0.01f, "%.2f")
    layer.yawJitter = drag(engine, "yawJitter", layer.yawJitter, 0f, 360f, 1f, "%.0f")
    layer.alignToNormal = drag(engine, "alignToNormal", layer.alignToNormal, 0f, 1f, 0.01f, "%.2f")
}

/** A bounded drag row; a saved value out of range is only clamped once the user drags it. */
private fun drag(engine: Engine, name: String, value: Float, min: Float, max: Float, speed: Float, format: String): Float {
    val v = floatArrayOf(value)
    var changed = false
    inspectorRow(engine.stringManager, name, "component.FoliageLayer.$name") {
        ImGui.setNextItemWidth(-1f)
        changed = ImGui.dragFloat("##value", v, speed, min, max, format)
    }
    return if (changed) v[0].coerceIn(min, maxOf(min, max)) else value
}
