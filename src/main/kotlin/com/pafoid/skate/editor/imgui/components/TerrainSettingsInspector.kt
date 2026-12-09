package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.imgui.ImGuiIds
import com.pafoid.skate.editor.imgui.InspectorLayout
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.terrain.TerrainInspectorEdits
import com.pafoid.skate.editor.terrain.TerrainInspectorEdits.StepKind
import com.pafoid.skate.editor.terrain.TerrainRanges
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainLayer
import com.pafoid.skate.engine.ecs.components.TerrainSource
import com.pafoid.skate.engine.procedural.CellularDistance
import com.pafoid.skate.engine.procedural.CellularReturn
import com.pafoid.skate.engine.procedural.FractalKind
import com.pafoid.skate.engine.procedural.NoiseKind
import com.pafoid.skate.engine.procedural.NoiseSettings
import com.pafoid.skate.engine.procedural.WarpKind
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.BiomeClimate
import com.pafoid.skate.engine.terrain.BiomeSource
import com.pafoid.skate.engine.terrain.CurvePoint
import com.pafoid.skate.engine.terrain.FalloffShape
import com.pafoid.skate.engine.terrain.LayerRule
import com.pafoid.skate.engine.terrain.ScatterRule
import com.pafoid.skate.engine.terrain.TerrainRecipe
import com.pafoid.skate.engine.terrain.TerrainStep
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import imgui.ImGui
import imgui.flag.ImGuiDir
import imgui.type.ImInt
import imgui.type.ImString

/**
 * The terrain's recipe, material layers, biomes (layer and scatter rules), biome source and climate in the terrain
 * inspector (REN-51). Terrain data is immutable, so each widget returns a new value and the section writes it into the
 * component when it differs; the inspector edit tracker snapshots these fields (`InspectorEditTracker.STRUCTURED`) and
 * makes each finished gesture one undo step. Every list can add, remove and reorder; removing or moving a layer or a
 * biome remaps the indices that point at it (see [TerrainInspectorEdits]).
 *
 * Labels are `component.TerrainComponent.<key>` with a `.tooltip` sibling; helpers take the key, so the string-key
 * scan resolves every call.
 */
internal class TerrainSettingsInspector(private val engine: Engine) {
    private val strings = engine.stringManager

    private enum class ListOp { UP, DOWN, REMOVE }

    // ---- sections ------------------------------------------------------------------------------------------------

    fun recipeSection(terrain: TerrainComponent) {
        if (!section("recipe")) return
        if (terrain.source != TerrainSource.PROCEDURAL) hint("recipe.dataSource")
        val steps = terrain.recipe.steps
        var out = steps
        var op: Pair<Int, ListOp>? = null
        steps.forEachIndexed { i, step ->
            val title = stepTitle(i, step)
            item(i, steps.size, title, canRemove = true) { out = TerrainInspectorEdits.set(out, i, step(step)) }?.let { op = i to it }
        }
        if (steps.isEmpty()) hint("recipe.empty")
        op?.let { (i, o) -> out = apply(out, i, o) }
        stepAdder()?.let { out = out + TerrainInspectorEdits.newStep(it) }
        if (out != steps) terrain.recipe = TerrainRecipe(out)
    }

    fun layersSection(terrain: TerrainComponent) {
        if (!section("layers")) return
        val layers = terrain.layers.toList()
        var out = layers
        var biomes = terrain.biomes.toList()
        var op: Pair<Int, ListOp>? = null
        layers.forEachIndexed { i, layer ->
            item(i, layers.size, layerTitle(i, layer), canRemove = true) { out = TerrainInspectorEdits.set(out, i, layer(i, layer)) }?.let { op = i to it }
        }
        op?.let { (i, o) ->
            val (l, b) = when (o) {
                ListOp.UP -> TerrainInspectorEdits.swapLayers(out, biomes, i, i - 1)
                ListOp.DOWN -> TerrainInspectorEdits.swapLayers(out, biomes, i, i + 1)
                ListOp.REMOVE -> TerrainInspectorEdits.removeLayer(out, biomes, i)
            }
            out = l; biomes = b
        }
        val canAdd = TerrainInspectorEdits.canAddLayer(out)
        if (!canAdd) ImGui.beginDisabled()
        if (addButton("layer.add")) out = out + TerrainLayer()
        if (!canAdd) ImGui.endDisabled()
        if (out != layers) { terrain.layers.clear(); terrain.layers.addAll(out) }
        if (biomes != terrain.biomes) { terrain.biomes.clear(); terrain.biomes.addAll(biomes) }
    }

    fun biomesSection(terrain: TerrainComponent) {
        if (!section("biomes")) return
        val source = BiomeSource.entries[choice("biomeSource", terrain.biomeSource, BiomeSource.entries)]
        if (source != terrain.biomeSource) terrain.biomeSource = source
        val biomes = terrain.biomes.toList()
        var out = biomes
        var climate = terrain.climate
        var op: Pair<Int, ListOp>? = null
        biomes.forEachIndexed { i, biome ->
            item(i, biomes.size, "${i + 1}. ${biome.name}", canRemove = true) { out = TerrainInspectorEdits.set(out, i, biome(biome, terrain.layers, out)) }
                ?.let { op = i to it }
        }
        if (biomes.isEmpty()) hint("biomes.empty")
        op?.let { (i, o) ->
            val (b, c) = when (o) {
                ListOp.UP -> TerrainInspectorEdits.swapBiomes(out, climate, i, i - 1)
                ListOp.DOWN -> TerrainInspectorEdits.swapBiomes(out, climate, i, i + 1)
                ListOp.REMOVE -> TerrainInspectorEdits.removeBiome(out, climate, i)
            }
            out = b; climate = c
        }
        if (addButton("biome.add")) out = out + TerrainInspectorEdits.newBiome(out.size)
        if (out != biomes) { terrain.biomes.clear(); terrain.biomes.addAll(out) }
        if (climate != terrain.climate) terrain.climate = climate
    }

    fun climateSection(terrain: TerrainComponent) {
        if (!section("climate")) return
        if (terrain.biomeSource != BiomeSource.PROCEDURAL) hint("climate.painted")
        val c = terrain.climate
        var out = c
        if (node("climate.temperature")) { out = out.copy(temperature = noise(out.temperature)); ImGui.treePop() }
        if (node("climate.moisture")) { out = out.copy(moisture = noise(out.moisture)); ImGui.treePop() }
        out = out.copy(lapseRate = float("climate.lapseRate", out.lapseRate, TerrainRanges.LAPSE_RATE))
        val size = int("climate.gridSize", out.gridSize, TerrainRanges.GRID_SIZE)
        if (size != out.gridSize) out = TerrainInspectorEdits.resizeGrid(out, size)
        out = grid("climate.grid", out, terrain.biomes)
        out = out.copy(borderSharpness = float("climate.borderSharpness", out.borderSharpness, TerrainRanges.BORDER_SHARPNESS))
        if (out != c) terrain.climate = out
    }

    // ---- values --------------------------------------------------------------------------------------------------

    private fun stepTitle(i: Int, step: TerrainStep): String {
        val kind = EnumLabels.of(strings, TerrainInspectorEdits.kindOf(step))
        val name = when (step) {
            is TerrainStep.Noise -> step.name
            is TerrainStep.DomainWarp -> step.name
            else -> ""
        }
        return if (name.isBlank()) "${i + 1}. $kind" else "${i + 1}. $kind: $name"
    }

    private fun step(step: TerrainStep): TerrainStep = when (step) {
        is TerrainStep.Noise -> {
            var s = step.copy(name = textField("step.name", step.name))
            s = s.copy(amplitude = float("step.amplitude", s.amplitude, TerrainRanges.STEP_AMPLITUDE))
            s = s.copy(offset = float("step.offset", s.offset, TerrainRanges.STEP_OFFSET))
            if (node("step.settings")) { s = s.copy(settings = noise(s.settings)); ImGui.treePop() }
            s
        }
        is TerrainStep.DomainWarp -> {
            var s = step.copy(name = textField("step.name", step.name))
            s = s.copy(strength = float("step.strength", s.strength, TerrainRanges.WARP_STRENGTH))
            if (node("step.settings")) { s = s.copy(settings = noise(s.settings)); ImGui.treePop() }
            s
        }
        is TerrainStep.Falloff -> {
            var s = step.copy(shape = FalloffShape.entries[choice("step.shape", step.shape, FalloffShape.entries)])
            s = s.copy(inner = float("step.inner", s.inner, TerrainRanges.atMost(TerrainRanges.FALLOFF_EDGE, s.outer)))
            s = s.copy(outer = float("step.outer", s.outer, TerrainRanges.atLeast(TerrainRanges.FALLOFF_EDGE, s.inner)))
            s.copy(floor = float("step.floor", s.floor, TerrainRanges.FALLOFF_FLOOR))
        }
        is TerrainStep.Terrace -> {
            val s = step.copy(steps = int("step.steps", step.steps, TerrainRanges.TERRACE_STEPS))
            s.copy(sharpness = float("step.sharpness", s.sharpness, TerrainRanges.UNIT))
        }
        is TerrainStep.Curve -> step.copy(points = curve("step.points", step.points))
        is TerrainStep.Clamp -> {
            val s = step.copy(min = float("step.min", step.min, TerrainRanges.atMost(TerrainRanges.CLAMP, step.max)))
            s.copy(max = float("step.max", s.max, TerrainRanges.atLeast(TerrainRanges.CLAMP, s.min)))
        }
    }

    /** Noise settings; the octave, cellular, ping-pong and warp values only show when they apply. */
    private fun noise(settings: NoiseSettings): NoiseSettings {
        var n = settings.copy(kind = NoiseKind.entries[choice("noise.kind", settings.kind, NoiseKind.entries)])
        n = n.copy(frequency = float("noise.frequency", n.frequency, TerrainRanges.FREQUENCY, format = "%.4f"))
        n = n.copy(fractal = FractalKind.entries[choice("noise.fractal", n.fractal, FractalKind.entries)])
        if (n.fractal != FractalKind.NONE) {
            n = n.copy(octaves = int("noise.octaves", n.octaves, TerrainRanges.OCTAVES))
            n = n.copy(lacunarity = float("noise.lacunarity", n.lacunarity, TerrainRanges.LACUNARITY))
            n = n.copy(gain = float("noise.gain", n.gain, TerrainRanges.GAIN))
            n = n.copy(weightedStrength = float("noise.weightedStrength", n.weightedStrength, TerrainRanges.WEIGHTED_STRENGTH))
        }
        if (n.fractal == FractalKind.PING_PONG) n = n.copy(pingPongStrength = float("noise.pingPongStrength", n.pingPongStrength, TerrainRanges.PING_PONG_STRENGTH))
        if (n.kind == NoiseKind.CELLULAR) {
            n = n.copy(cellularDistance = CellularDistance.entries[choice("noise.cellularDistance", n.cellularDistance, CellularDistance.entries)])
            n = n.copy(cellularReturn = CellularReturn.entries[choice("noise.cellularReturn", n.cellularReturn, CellularReturn.entries)])
            n = n.copy(cellularJitter = float("noise.cellularJitter", n.cellularJitter, TerrainRanges.CELLULAR_JITTER))
        }
        n = n.copy(warp = WarpKind.entries[choice("noise.warp", n.warp, WarpKind.entries)])
        if (n.warp != WarpKind.NONE) {
            n = n.copy(warpAmplitude = float("noise.warpAmplitude", n.warpAmplitude, TerrainRanges.WARP_AMPLITUDE))
            n = n.copy(warpFrequency = float("noise.warpFrequency", n.warpFrequency, TerrainRanges.WARP_FREQUENCY, format = "%.4f"))
        }
        n = n.copy(amplitude = float("noise.amplitude", n.amplitude, TerrainRanges.NOISE_AMPLITUDE))
        return n.copy(bias = float("noise.bias", n.bias, TerrainRanges.NOISE_BIAS))
    }

    private fun layerTitle(i: Int, layer: TerrainLayer): String {
        val name = layer.material.substringAfterLast('/').substringAfterLast(':').ifBlank { strings.getString("component.TerrainComponent.layer.noMaterial") }
        return "${i + 1}. $name"
    }

    private fun layer(index: Int, layer: TerrainLayer): TerrainLayer {
        var l = layer.copy(material = asset("layer.material", layer.material, AssetFolder.MATERIALS))
        l = l.copy(tilingMetres = float("layer.tilingMetres", l.tilingMetres, TerrainRanges.TILING))
        l = l.copy(triplanar = bool("layer.triplanar", l.triplanar))
        return l.copy(surface = surface("layer.surface", l.surface, index))
    }

    /** A combo over the built-in surfaces (REN-60); the first entry follows the layer's role in the default set. */
    private fun surface(key: String, value: String, index: Int): String {
        fun name(s: SurfaceType) = strings.getString("component.TerrainComponent.surface.${s.id}")
        val labels = arrayOf(strings.getString("component.TerrainComponent.layer.surface.byRole", name(SurfaceTypes.forLayerRole(index)))) +
            SurfaceTypes.ALL.map(::name)
        val picked = ImInt(if (value.isEmpty()) 0 else SurfaceTypes.ALL.indexOf(SurfaceTypes[value]) + 1)
        var out = value
        row(key) { if (ImGui.combo("##value", picked, labels, labels.size)) out = if (picked.get() == 0) "" else SurfaceTypes.ALL[picked.get() - 1].id }
        return out
    }

    /** [all] is every biome of the terrain as edited so far this frame: scatter ids must be unique across them. */
    private fun biome(biome: Biome, layers: List<TerrainLayer>, all: List<Biome>): Biome {
        var b = biome.copy(name = textField("biome.name", biome.name))
        b = b.copy(debugColor = color("biome.debugColor", b.debugColor))
        if (node("biome.layerRules", b.layerRules.size)) {
            var rules = b.layerRules
            var op: Pair<Int, ListOp>? = null
            b.layerRules.forEachIndexed { i, rule ->
                item(i, b.layerRules.size, layerTitle(rule.layer, layers.getOrElse(rule.layer) { TerrainLayer() }), canRemove = true) {
                    rules = TerrainInspectorEdits.set(rules, i, layerRule(rule, layers))
                }?.let { op = i to it }
            }
            op?.let { (i, o) -> rules = apply(rules, i, o) }
            if (addButton("rule.add")) rules = rules + LayerRule()
            b = b.copy(layerRules = rules)
            ImGui.treePop()
        }
        if (node("biome.scatter", b.scatter.size)) {
            var rules = b.scatter
            var op: Pair<Int, ListOp>? = null
            val duplicates = TerrainInspectorEdits.duplicateScatterIds(all)
            b.scatter.forEachIndexed { i, rule ->
                item(i, b.scatter.size, "${i + 1}. ${rule.id}", canRemove = true) {
                    rules = TerrainInspectorEdits.set(rules, i, scatter(rule, rule.id in duplicates))
                }
                    ?.let { op = i to it }
            }
            op?.let { (i, o) -> rules = apply(rules, i, o) }
            // EDT-96 (REN-37): a unique id, since seeds and remembered state are keyed by it
            if (addButton("scatter.add")) rules = rules + TerrainInspectorEdits.newScatterRule(all + b.copy(scatter = rules))
            b = b.copy(scatter = rules)
            ImGui.treePop()
        }
        return b
    }

    private fun layerRule(rule: LayerRule, layers: List<TerrainLayer>): LayerRule {
        var r = rule.copy(layer = layerIndex("rule.layer", rule.layer, layers))
        r = r.copy(weight = float("rule.weight", r.weight, TerrainRanges.WEIGHT))
        r = r.copy(minHeight = float("rule.minHeight", r.minHeight, TerrainRanges.atMost(TerrainRanges.HEIGHT, r.maxHeight)))
        r = r.copy(maxHeight = float("rule.maxHeight", r.maxHeight, TerrainRanges.atLeast(TerrainRanges.HEIGHT, r.minHeight)))
        r = r.copy(minSlope = float("rule.minSlope", r.minSlope, TerrainRanges.atMost(TerrainRanges.SLOPE, r.maxSlope)))
        r = r.copy(maxSlope = float("rule.maxSlope", r.maxSlope, TerrainRanges.atLeast(TerrainRanges.SLOPE, r.minSlope)))
        r = r.copy(blendHeight = float("rule.blendHeight", r.blendHeight, TerrainRanges.BLEND_HEIGHT))
        return r.copy(blendSlope = float("rule.blendSlope", r.blendSlope, TerrainRanges.BLEND_SLOPE))
    }

    private fun scatter(rule: ScatterRule, duplicate: Boolean): ScatterRule {
        var s = rule.copy(id = textField("scatter.id", rule.id))
        if (duplicate) hint("scatter.id.duplicate")
        s = s.copy(model = asset("scatter.model", s.model, AssetFolder.MODELS))
        s = s.copy(material = asset("scatter.material", s.material, AssetFolder.MATERIALS))
        s = s.copy(prefab = asset("scatter.prefab", s.prefab, AssetFolder.PREFABS))
        s = s.copy(foliageType = foliage("scatter.foliageType", s.foliageType))
        s = s.copy(densityPer100m2 = float("scatter.densityPer100m2", s.densityPer100m2, TerrainRanges.DENSITY))
        s = s.copy(minSpacing = float("scatter.minSpacing", s.minSpacing, TerrainRanges.SPACING))
        s = s.copy(minHeight = float("scatter.minHeight", s.minHeight, TerrainRanges.atMost(TerrainRanges.HEIGHT, s.maxHeight)))
        s = s.copy(maxHeight = float("scatter.maxHeight", s.maxHeight, TerrainRanges.atLeast(TerrainRanges.HEIGHT, s.minHeight)))
        s = s.copy(minSlope = float("scatter.minSlope", s.minSlope, TerrainRanges.atMost(TerrainRanges.SLOPE, s.maxSlope)))
        s = s.copy(maxSlope = float("scatter.maxSlope", s.maxSlope, TerrainRanges.atLeast(TerrainRanges.SLOPE, s.minSlope)))
        s = s.copy(scaleMin = float("scatter.scaleMin", s.scaleMin, TerrainRanges.atMost(TerrainRanges.SCALE, s.scaleMax)))
        s = s.copy(scaleMax = float("scatter.scaleMax", s.scaleMax, TerrainRanges.atLeast(TerrainRanges.SCALE, s.scaleMin)))
        s = s.copy(yawJitter = float("scatter.yawJitter", s.yawJitter, TerrainRanges.YAW_JITTER))
        s = s.copy(alignToNormal = float("scatter.alignToNormal", s.alignToNormal, TerrainRanges.UNIT))
        s = s.copy(collider = bool("scatter.collider", s.collider))
        s = s.copy(avoidStamps = bool("scatter.avoidStamps", s.avoidStamps))
        s = s.copy(streamRadius = float("scatter.streamRadius", s.streamRadius, TerrainRanges.STREAM_RADIUS))
        s = s.copy(fadeStart = float("scatter.fadeStart", s.fadeStart, TerrainRanges.atMost(TerrainRanges.STREAM_RADIUS, s.streamRadius)))
        s = s.copy(maxEntities = int("scatter.maxEntities", s.maxEntities, TerrainRanges.MAX_ENTITIES))
        return s.copy(respawnAfterSeconds = float("scatter.respawnAfterSeconds", s.respawnAfterSeconds, TerrainRanges.RESPAWN))
    }

    // ---- widgets (each helper takes the key under component.TerrainComponent) -------------------------------------

    /** A collapsing section header with its tooltip. */
    private fun section(key: String): Boolean {
        val open = fittedHeader(strings.getString("component.TerrainComponent.$key"), "component.TerrainComponent.$key")
        Tooltips.showIfPresent(strings, "component.TerrainComponent.$key.tooltip")
        return open
    }

    /** A tree node with its tooltip; the caller pops it when it returns true. */
    private fun node(key: String, count: Int? = null): Boolean {
        val text = strings.getString("component.TerrainComponent.$key").let { if (count == null) it else "$it ($count)" }
        val room = ImGui.getContentRegionAvailX() - ImGui.getTreeNodeToLabelSpacing()
        if (expandAll) ImGui.setNextItemOpen(true)
        val open = ImGui.treeNode("${InspectorLayout.fit(text, room) { ImGui.calcTextSize(it).x }}###$key")
        Tooltips.showIfPresent(strings, "component.TerrainComponent.$key.tooltip")
        return open
    }

    /** A labelled row (the shared EDT-100 layout) with the field's tooltip. */
    private fun row(key: String, control: () -> Unit) {
        MImGui.row(strings.getString("component.TerrainComponent.$key"), key) {
            control()
            Tooltips.showIfPresent(strings, "component.TerrainComponent.$key.tooltip")
        }
    }

    private fun hint(key: String) = wrappedHint(strings.getString("component.TerrainComponent.$key"))

    private fun addButton(key: String): Boolean =
        strings.tippedWith(MImGui.fitButton(strings.getString("component.TerrainComponent.$key") + "##$key"), "component.TerrainComponent.$key.tooltip")

    /** A bounded drag; an out-of-range saved value is only clamped once the user drags it. */
    private fun float(key: String, value: Float, range: FieldRange, format: String = "%.3f"): Float {
        val v = floatArrayOf(value)
        var changed = false
        row(key) {
            changed = ImGui.dragFloat("##value", v, range.floatSpeed(0.1f), range.min.toFloat(), range.max.toFloat(), format)
        }
        return if (changed) range.clamp(v[0]) else value
    }

    private fun int(key: String, value: Int, range: FieldRange): Int {
        val v = intArrayOf(value)
        var changed = false
        row(key) { changed = MImGui.dragIntRanged("##value", v, 0.1f, range) }
        return if (changed) range.clamp(v[0]) else value
    }

    private fun bool(key: String, value: Boolean): Boolean {
        var out = value
        row(key) { if (ImGui.checkbox("##value", value)) out = !value }
        return out
    }

    private fun textField(key: String, value: String): String {
        val buffer = ImString(value, 128)
        var out = value
        row(key) { if (ImGui.inputText("##value", buffer)) out = buffer.get() }
        return out
    }

    /** A combo over [values]; returns the picked index. */
    private fun choice(key: String, value: Enum<*>, values: List<Enum<*>>): Int {
        val labels = EnumLabels.all(strings, values)
        val index = ImInt(value.ordinal)
        row(key) { ImGui.combo("##value", index, labels, labels.size) }
        return index.get()
    }

    private fun color(key: String, value: List<Float>): List<Float> {
        val rgb = TerrainInspectorEdits.rgb(value)
        var out = value
        row(key) { if (ImGui.colorEdit3("##value", rgb)) out = rgb.toList() }
        return out
    }

    /** A material layer picked by its number and material name. */
    private fun layerIndex(key: String, value: Int, layers: List<TerrainLayer>): Int {
        val labels = layers.mapIndexed { i, l -> layerTitle(i, l) }.toTypedArray()
        if (labels.isEmpty()) return value
        val index = ImInt(value.coerceIn(0, labels.size - 1))
        var out = value
        row(key) { if (ImGui.combo("##value", index, labels, labels.size)) out = index.get() }
        return out
    }

    /** An asset path: the current file, a picker and a drop target for files dragged from the Asset Browser. */
    /** EDT-158: a scatter rule's `.skfoliage` (None: the rule scatters its model or prefab). */
    private fun foliage(key: String, value: String): String {
        var out = value
        row(key) { FoliageTypePicker.combo(engine, "terrain.$key", value, allowNone = true) { out = it } }
        FoliageTypePicker.flag(engine, value)
        return out
    }

    private fun asset(key: String, value: String, kind: AssetFolder): String {
        var out = value
        row(key) {
            AssetRefPicker.combo(engine, "terrain.$key", value.ifEmpty { null }, kind) { out = it.orEmpty() }
            AssetRefPicker.dropTarget(kind) { out = it }
        }
        if (value.isNotEmpty()) {
            ImGui.textDisabled(InspectorLayout.fit(value, ImGui.getContentRegionAvailX()) { ImGui.calcTextSize(it).x })
            AssetRefPicker.flag(engine, value, kind)
        }
        return out
    }

    /** The Whittaker grid: one biome combo per cell, rows by moisture, columns by temperature. */
    private fun grid(key: String, climate: BiomeClimate, biomes: List<Biome>): BiomeClimate {
        val names = biomes.mapIndexed { i, b -> "${i + 1}. ${b.name}" }.toTypedArray()
        val label = strings.getString("component.TerrainComponent.$key")
        ImGui.pushTextWrapPos(0f)
        ImGui.textUnformatted(label)
        ImGui.popTextWrapPos()
        Tooltips.showIfPresent(strings, "component.TerrainComponent.$key.tooltip")
        if (names.isEmpty()) return climate
        var out = climate
        val n = climate.gridSize
        if (!ImGui.beginTable("##$key", n)) return climate
        for (row in 0 until n) {
            ImGui.tableNextRow()
            for (col in 0 until n) {
                ImGui.tableNextColumn()
                val index = ImInt(TerrainInspectorEdits.gridCell(climate, row, col).coerceIn(0, names.size - 1))
                ImGui.setNextItemWidth(-1f)
                if (ImGui.combo("##cell$row.$col", index, names, names.size)) out = TerrainInspectorEdits.setGridCell(out, row, col, index.get())
                Tooltips.showIfPresent(strings, "component.TerrainComponent.$key.tooltip")
            }
        }
        ImGui.endTable()
        return out
    }

    /** Curve points as (x, y) pairs; x stays between its neighbours. */
    private fun curve(key: String, points: List<CurvePoint>): List<CurvePoint> {
        if (!node(key, points.size)) return points
        var out = points
        var remove = -1
        points.forEachIndexed { i, p ->
            ImGui.pushID(i)
            val canRemove = TerrainInspectorEdits.canRemoveCurvePoint(points)
            if (!canRemove) ImGui.beginDisabled()
            if (strings.tippedWith(ImGui.button("-##remove"), "inspector.list.remove.tooltip")) remove = i
            if (!canRemove) ImGui.endDisabled()
            ImGui.sameLine()
            val xy = floatArrayOf(p.x, p.y)
            ImGui.setNextItemWidth(-1f)
            if (ImGui.dragFloat2("##xy", xy, TerrainRanges.CURVE.step.toFloat(), TerrainRanges.CURVE.min.toFloat(), TerrainRanges.CURVE.max.toFloat(), "%.3f")) {
                out = TerrainInspectorEdits.moveCurvePoint(out, i, xy[0], xy[1])
            }
            Tooltips.showIfPresent(strings, "component.TerrainComponent.$key.tooltip")
            ImGui.popID()
        }
        if (remove >= 0) out = TerrainInspectorEdits.remove(out, remove)
        if (strings.tippedWith(MImGui.fitButton(strings.getString("component.TerrainComponent.step.addPoint") + "##addPoint"), "component.TerrainComponent.step.addPoint.tooltip")) {
            out = TerrainInspectorEdits.addCurvePoint(out)
        }
        ImGui.treePop()
        return out
    }

    /** The "add step" combo and button; returns the kind to add. */
    private fun stepAdder(): StepKind? {
        val labels = EnumLabels.all(strings, StepKind.entries)
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() * 0.5f)
        ImGui.combo("##newStep", newStepKind, labels, labels.size)
        Tooltips.showIfPresent(strings, "component.TerrainComponent.step.kind.tooltip")
        MImGui.sameLineIfFits(MImGui.buttonWidth(strings.getString("component.TerrainComponent.step.add")))
        return if (addButton("step.add")) StepKind.entries[newStepKind.get()] else null
    }

    /**
     * One list item: up, down and remove buttons, then a tree node titled [title] whose body is [body]; in a narrow
     * dock the node goes under the buttons. Returns the button pressed (the caller applies it after the loop, so the
     * list is never changed while it is drawn).
     */
    private fun item(index: Int, size: Int, title: String, canRemove: Boolean, body: () -> Unit): ListOp? {
        var op: ListOp? = null
        ImGui.pushID(index)
        val spacing = ImGui.getStyle().itemSpacingX
        val buttons = 2f * (ImGui.getFrameHeight() + spacing) + MImGui.buttonWidth("-") + spacing
        val nodeBeside = ImGui.getContentRegionAvailX() - buttons >= ImGui.getTreeNodeToLabelSpacing() + ImGui.getFontSize() * 4f
        if (ImGui.arrowButton("##up", ImGuiDir.Up) && index > 0) op = ListOp.UP
        Tooltips.showIfPresent(strings, "inspector.list.up.tooltip")
        MImGui.sameLineIfFits(ImGui.getFrameHeight())
        if (ImGui.arrowButton("##down", ImGuiDir.Down) && index < size - 1) op = ListOp.DOWN
        Tooltips.showIfPresent(strings, "inspector.list.down.tooltip")
        MImGui.sameLineIfFits(MImGui.buttonWidth("-"))
        if (!canRemove) ImGui.beginDisabled()
        if (strings.tippedWith(ImGui.button("-##remove"), "inspector.list.remove.tooltip")) op = ListOp.REMOVE
        if (!canRemove) ImGui.endDisabled()
        if (nodeBeside) ImGui.sameLine()
        val room = ImGui.getContentRegionAvailX() - ImGui.getTreeNodeToLabelSpacing()
        if (expandAll) ImGui.setNextItemOpen(true)
        if (ImGui.treeNode("${InspectorLayout.fit(title, room) { ImGui.calcTextSize(it).x }}###item")) {
            body()
            ImGui.treePop()
        }
        ImGui.popID()
        return op
    }

    private fun <T> apply(list: List<T>, i: Int, op: ListOp): List<T> = when (op) {
        ListOp.UP -> TerrainInspectorEdits.swap(list, i, i - 1)
        ListOp.DOWN -> TerrainInspectorEdits.swap(list, i, i + 1)
        ListOp.REMOVE -> TerrainInspectorEdits.remove(list, i)
    }

    companion object {
        /**
         * A collapsing header showing [text] shortened to the width ("..."), with the stable ID [id] (`text###id`).
         * ImGui sizes a header by its whole label, so a long title in a narrow dock widened the window (REN-51).
         */
        fun fittedHeader(text: String, id: String): Boolean {
            val room = ImGui.getContentRegionAvailX() - ImGui.getTreeNodeToLabelSpacing() - ImGui.getStyle().framePaddingX
            return ImGui.collapsingHeader(ImGuiIds.stable(InspectorLayout.fit(text, room) { ImGui.calcTextSize(it).x }, id))
        }

        /** Kind picked in the "add step" combo, per editor session (not saved). */
        private val newStepKind = ImInt(0)

        /** Opens every tree node and list item, so headless layout tests see the whole inspector. */
        internal var expandAll = false
    }
}
