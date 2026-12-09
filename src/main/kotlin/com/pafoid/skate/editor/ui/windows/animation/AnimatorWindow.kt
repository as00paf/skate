package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.Editor
import com.pafoid.skate.editor.animation.AnimatorControllerCatalog
import com.pafoid.skate.editor.animation.controllereditor.AnimatorLayout
import com.pafoid.skate.editor.animation.controllereditor.AnimatorWindowController
import com.pafoid.skate.editor.animation.controllereditor.AnimatorWindowWiring
import com.pafoid.skate.editor.animation.controllereditor.ControllerGraphView.Companion.NODE_H
import com.pafoid.skate.editor.animation.controllereditor.ControllerGraphView.Companion.NODE_W
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.animation.graph.LayerBlend
import com.pafoid.skate.engine.animation.graph.LayerDef
import com.pafoid.skate.engine.animation.graph.MaskPreset
import com.pafoid.skate.engine.animation.graph.NodePos
import com.pafoid.skate.engine.animation.graph.ParameterDef
import com.pafoid.skate.engine.animation.graph.ParameterType
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.getComponent
import imgui.ImGui
import imgui.flag.ImGuiFocusedFlags
import imgui.flag.ImGuiKey
import imgui.flag.ImGuiWindowFlags

/**
 * Animator window (ANI-21): builds and edits animator controllers (`*.controller.json`) as a state graph. Parameters
 * and states on the left, the graph in the middle, the inspector of the selection on the right. Every edit is
 * undoable; Save writes the file and rebuilds the characters that use it. In play mode the graph shows the preview
 * character's active state, crossfades and events, and its parameters can be changed live.
 * All state and actions live in [AnimatorWindowController]; this class only draws and forwards input.
 */
class AnimatorWindow(
    private val engine: Engine,
    editor: Editor,
    private val projectManager: ProjectManager,
    private val controller: AnimatorWindowController = AnimatorWindowWiring.create(engine, editor, projectManager),
) : EditorWindow("window.animator") {

    override val icon: String get() = Icons.PROJECT_DIAGRAM
    override val relatedWindows: List<String> get() = listOf("window.animation_editor", "window.properties")

    private val strings = engine.stringManager

    private val ui = AnimatorUi(strings)
    private val canvas = AnimatorCanvas(controller, strings, projectManager, ui)
    private val inspector = AnimatorInspector(engine, projectManager, controller, strings, ui)

    override fun imgui() {
        // The window scrolls vertically (its scrollbar) when a small window cannot hold the panels; the wheel stays
        // with the graph's zoom and the side panels' own scrolling.
        if (beginWindow(strings, ImGuiWindowFlags.NoScrollWithMouse)) {
            // The toolbar is the header's tools row, with Maximize and `?` at its right end.
            header(strings) { toolbar() }
            controller.message?.let { ui.wrapped { MImGui.errorText(it) } }
            val doc = controller.document
            if (doc == null) {
                emptyPage()
            } else {
                if (doc.readOnly) readOnlyBanner()
                shortcuts()
                panels()
            }
            probe(PANEL_WINDOW)
        }
        ImGui.end()
    }

    /** Parameters and states | graph | inspector, sized from the font and shared out of the window's width (ANI-25). */
    private fun panels() {
        val widths = AnimatorLayout.panelWidths(ImGui.getContentRegionAvailX(), ImGui.getFontSize().toFloat(), ImGui.getStyle().itemSpacingX)
        val height = ImGui.getContentRegionAvailY().coerceAtLeast(ImGui.getFontSize() * AnimatorLayout.MIN_PANEL_HEIGHT_EMS)
        if (ImGui.beginChild("##animator_left", widths.left, height, true)) { parametersPanel(); statesList(); layersPanel(); probe(PANEL_LEFT) }
        ImGui.endChild()
        ImGui.sameLine()
        if (ImGui.beginChild("##animator_canvas_area", widths.canvas, height, true, ImGuiWindowFlags.NoScrollbar or ImGuiWindowFlags.NoScrollWithMouse)) canvas.render()
        ImGui.endChild()
        ImGui.sameLine()
        if (ImGui.beginChild("##animator_inspector", widths.right, height, true)) { inspector.render(); probe(PANEL_INSPECTOR) }
        ImGui.endChild()
    }

    private fun toolbar() {
        val doc = controller.document
        val current = doc?.let { (if (it.dirty) "* " else "") + AnimatorControllerCatalog.displayName(it.path) }
            ?: strings.getString("lbl.animator_window.choose")
        val newLabel = ui.fit("${Icons.PLUS} ${strings.getString("btn.animator_window.new")}")
        val saveLabel = ui.fit("${Icons.SAVE} ${strings.getString("btn.animator_window.save")}")
        val buttons = if (doc == null) listOf(newLabel) else listOf(newLabel, saveLabel)
        val comboLabel = strings.label("lbl.animator_window.controller")
        val row = ui.trailing(buttons.map(ui::buttonWidth), strings.getString("lbl.animator_window.controller"), maxField = ui.em(14f))
        if (ImGui.beginCombo(comboLabel, current)) {
            for (path in AnimatorControllerCatalog.shared.options(doc?.path)) {
                if (ImGui.selectable("${AnimatorControllerCatalog.displayName(path)}###animator_open:$path", path == doc?.path)) controller.open(path)
                Tooltips.always(path)
            }
            ImGui.endCombo()
        }
        Tooltips.always(strings.getString("lbl.animator_window.controller.tooltip"))
        row.next()
        if (strings.tipped(ImGui.button(newLabel), "btn.animator_window.new")) controller.newController()
        if (doc == null) return
        row.next()
        ImGui.beginDisabled(!doc.dirty || doc.readOnly)
        if (strings.tipped(ImGui.button(saveLabel), "btn.animator_window.save")) controller.save()
        ImGui.endDisabled()

        val preview = controller.preview?.gameObject?.name ?: strings.getString("lbl.animator_window.preview_none")
        val previewText = strings.getString("lbl.animator_window.preview", preview)
        ui.flow(ImGui.calcTextSize(previewText).x)
        ImGui.text(previewText)
        val useSelected = ui.fit(strings.getString("btn.animator_window.use_selected"))
        ui.flow(ui.buttonWidth(useSelected))
        if (strings.tipped(ImGui.button(useSelected), "btn.animator_window.use_selected")) {
            engine.sceneManager.currentScene?.selectedGameObject?.getComponent<Animator>()?.let { controller.preview = it }
        }
        if (controller.canUseOnPreview) {
            val useOn = ui.fit(strings.getString("btn.animator_window.use_on_preview", preview))
            ui.flow(ui.buttonWidth(useOn))
            if (strings.tipped(ImGui.button(useOn), "btn.animator_window.use_on_preview")) controller.usePreviewOnDocument()
        }
        if (controller.liveMachine != null) {
            val live = strings.getString("lbl.animator_window.live")
            ui.flow(ImGui.calcTextSize(live).x)
            MImGui.successText(live)
            Tooltips.always(strings.getString("lbl.animator_window.live.tooltip"))
        }
    }

    private fun emptyPage() {
        ImGui.spacing()
        ui.textWrapped(strings.getString("lbl.animator_window.empty"))
        if (strings.tipped(ImGui.button(ui.fit(strings.getString("btn.animator_window.new"))), "btn.animator_window.new")) controller.newController()
    }

    private fun readOnlyBanner() {
        ui.wrapped { MImGui.warningText(strings.getString("lbl.animator_window.read_only")) }
        val copy = ui.fit(strings.getString("btn.animator_window.make_copy"))
        ui.flow(ui.buttonWidth(copy))
        if (strings.tipped(ImGui.button(copy), "btn.animator_window.make_copy")) controller.makeProjectCopy()
    }

    private fun shortcuts() {
        if (!ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows) || ImGui.getIO().wantTextInput) return
        val ctrl = ImGui.getIO().keyCtrl
        when {
            ImGui.isKeyPressed(ImGuiKey.Escape) -> controller.transitions.cancelConnect()
            ImGui.isKeyPressed(ImGuiKey.Delete) -> controller.deleteSelection()
            ctrl && ImGui.isKeyPressed(ImGuiKey.D) -> controller.duplicateSelection()
            ctrl && ImGui.isKeyPressed(ImGuiKey.C) -> controller.copySelection()
            ctrl && ImGui.isKeyPressed(ImGuiKey.V) -> controller.paste()
            !ctrl && ImGui.isKeyPressed(ImGuiKey.F) -> canvas.requestFrame()
        }
    }

    private fun parametersPanel() {
        val doc = controller.document ?: return
        ui.section(strings.getString("lbl.animator_window.parameters"))
        ImGui.beginDisabled(doc.readOnly)
        ParameterType.entries.forEachIndexed { i, type ->
            val key = "btn.animator_window.add_${type.name.lowercase()}"
            val label = ui.fit("${Icons.PLUS} ${strings.getString(key)}")
            if (i > 0) ui.flow(ui.buttonWidth(label))
            if (strings.tipped(ui.iconLabelButton(label), key)) controller.parameterEdits.add(type)
        }
        ImGui.endDisabled()
        val params = controller.parameters()
        if (params.isEmpty()) ui.wrapped { MImGui.textDisabled(strings.getString("lbl.animator_window.no_parameters")) }
        val live = controller.liveMachine != null
        for (p in params) {
            ImGui.pushID("param:${p.name}")
            ImGui.separator()
            ImGui.beginDisabled(doc.readOnly)
            val row = ui.trailing(listOf(ui.iconButtonWidth()))
            ui.textCommit("param_name:${p.name}", "##name", p.name)?.let { controller.parameterEdits.rename(p.name, it) }
            Tooltips.always(strings.getString("lbl.animator_window.parameter_name.tooltip"))
            row.next()
            if (strings.tippedWith(ui.iconButton(Icons.TRASH), "btn.animator_window.remove_parameter.tooltip")) controller.parameterEdits.remove(p.name)
            ImGui.endDisabled()
            val tag = when {
                controller.isRequest(p) -> "lbl.animator_window.request" to strings.getString("lbl.animator_window.request.tooltip", p.name)
                !controller.isDeclared(p.name) -> "lbl.animator_window.inferred" to strings.getString("lbl.animator_window.inferred.tooltip")
                else -> null
            }
            ImGui.beginDisabled(doc.readOnly)
            val typeWidth = AnimatorLayout.share(ImGui.getContentRegionAvailX(), ui.em(7f))
            ImGui.setNextItemWidth(typeWidth)
            if (ImGui.beginCombo("##type", ui.typeName(p.type))) {
                for (t in ParameterType.entries) if (ImGui.selectable(ui.typeName(t), t == p.type)) controller.parameterEdits.set(p.name, t, p.default)
                ImGui.endCombo()
            }
            Tooltips.always(strings.getString("lbl.animator_window.parameter_type.tooltip"))
            ImGui.endDisabled()
            ui.flow(ui.em(AnimatorLayout.MIN_VALUE_EMS))
            if (live) liveValue(p) else defaultValue(p, doc.readOnly)
            tag?.let { (key, tooltip) ->
                val text = strings.getString(key)
                ui.flow(ImGui.calcTextSize(text).x)
                MImGui.textDisabled(text)
                Tooltips.always(tooltip)
            }
            ImGui.popID()
        }
        writtenByCharacter(doc.readOnly)
    }

    /**
     * ANI-26: the parameters the preview character writes every frame (GPL-31,
     * `CharacterAnimationDriver.writtenParameters`) that the controller does not declare yet, each with a one-click
     * declare.
     */
    private fun writtenByCharacter(readOnly: Boolean) {
        val written = controller.parameterEdits.characterParameters()
        if (written.isEmpty()) return
        ui.section(strings.getString("lbl.animator_window.written_by_character"))
        ui.wrapped { MImGui.textDisabled(strings.getString("lbl.animator_window.written_by_character_help")) }
        ImGui.beginDisabled(readOnly)
        for (p in written) {
            ImGui.pushID("written:${p.name}")
            val label = ui.fit(strings.getString("btn.animator_window.declare"))
            ImGui.alignTextToFramePadding()
            ui.textWrapped("${p.name} (${ui.typeName(p.type)})")
            Tooltips.always(strings.getString("lbl.animator_window.written_parameter.tooltip", p.name))
            ui.flow(ui.buttonWidth(label))
            if (strings.tipped(ImGui.button(label), "btn.animator_window.declare")) controller.parameterEdits.declareCharacterParameter(p.name)
            ImGui.popID()
        }
        if (written.size > 1) {
            ui.buttonRow("btn.animator_window.declare_all" to { controller.parameterEdits.declareAllCharacterParameters() })
        }
        ImGui.endDisabled()
    }

    private fun defaultValue(p: ParameterDef, readOnly: Boolean) {
        ImGui.beginDisabled(readOnly)
        when (p.type) {
            ParameterType.FLOAT -> {
                ImGui.setNextItemWidth(ImGui.getContentRegionAvailX().coerceAtMost(ui.em(6f)))
                ui.floatCommit("param_default:${p.name}", "##default", p.default, 0.05f, -1e6f, 1e6f, "%.2f")
                    ?.let { controller.parameterEdits.set(p.name, p.type, it) }
            }
            ParameterType.BOOL -> if (ImGui.checkbox("##default", p.default != 0f)) controller.parameterEdits.set(p.name, p.type, if (p.default != 0f) 0f else 1f)
            ParameterType.TRIGGER -> MImGui.textDisabled(strings.getString("lbl.animator_window.trigger_default"))
        }
        Tooltips.always(strings.getString("lbl.animator_window.parameter_default.tooltip"))
        ImGui.endDisabled()
    }

    private fun liveValue(p: ParameterDef) {
        val value = controller.liveValue(p) ?: return
        when (p.type) {
            ParameterType.FLOAT -> {
                val buf = floatArrayOf(value)
                ImGui.setNextItemWidth(ImGui.getContentRegionAvailX().coerceAtMost(ui.em(6f)))
                if (ImGui.dragFloat("##live", buf, 0.05f)) controller.setLive(p, buf[0])
            }
            ParameterType.BOOL -> if (ImGui.checkbox("##live", value != 0f)) controller.setLive(p, if (value != 0f) 0f else 1f)
            ParameterType.TRIGGER -> if (strings.tipped(ui.iconLabelButton(strings.getString("btn.animator_window.fire")), "btn.animator_window.fire")) controller.setLive(p, 1f)
        }
        Tooltips.always(strings.getString("lbl.animator_window.live_value.tooltip"))
    }

    private fun statesList() {
        val doc = controller.document ?: return
        val asset = doc.asset
        ImGui.spacing()
        val layer = controller.graph
        ui.section(if (layer == null) strings.getString("lbl.animator_window.states") else strings.getString("lbl.animator_window.states_of_layer", layer))
        graphPicker()
        ImGui.beginDisabled(doc.readOnly)
        if (strings.tipped(ui.iconLabelButton("${Icons.PLUS} ${strings.getString("btn.animator_window.add_state")}"), "btn.animator_window.add_state")) {
            val (cx, cy) = canvas.centre()
            controller.addState(NodePos(cx - NODE_W / 2, cy - NODE_H / 2))
        }
        ImGui.endDisabled()
        val active = controller.graphMachine?.currentState
        for (s in asset.states) {
            val marks = buildString {
                if (s.name == asset.defaultState) append("${Icons.PLAY} ")
                append(s.name)
                if (s.motion.isEmpty()) append("  (${strings.getString("lbl.animator_window.no_clip")})")
                if (s.name == active) append("  ${strings.getString("lbl.animator_window.active")}")
            }
            if (ui.wrappedSelectable("###state:${s.name}", marks, s.name in controller.selectedNodes)) {
                controller.select(s.name, ImGui.getIO().keyCtrl)
            }
        }
    }

    /**
     * EDT-168: the controller's layers (ANI-57), played over the states above in list order: name, order, blend mode,
     * weight and mask, with their own states listed. Every change is one undo step.
     */
    private fun layersPanel() {
        val doc = controller.document ?: return
        val edits = controller.layers
        ImGui.spacing()
        ui.section(strings.getString("lbl.animator_window.layers"))
        ImGui.beginDisabled(doc.readOnly)
        if (strings.tipped(ui.iconLabelButton("${Icons.PLUS} ${strings.getString("btn.animator_window.add_layer")}"), "btn.animator_window.add_layer")) edits.add()
        ImGui.endDisabled()
        val layers = edits.layers()
        if (layers.isEmpty()) ui.wrapped { MImGui.textDisabled(strings.getString("lbl.animator_window.no_layers")) }
        layers.forEachIndexed { index, layer ->
            ImGui.pushID("layer:${layer.name}")
            ImGui.separator()
            ImGui.beginDisabled(doc.readOnly)
            val row = ui.trailing(List(4) { ui.iconButtonWidth() })
            ui.textCommit("layer_name:${layer.name}", "##name", layer.name)?.let { edits.rename(layer.name, it) }
            Tooltips.always(strings.getString("lbl.animator_window.layer_name.tooltip"))
            ImGui.endDisabled()
            row.next()
            // EDT-169: open the layer's own states and transitions in the graph (again: back to the base states)
            val shown = controller.graph == layer.name
            if (strings.tippedWith(ui.iconButton(Icons.PROJECT_DIAGRAM), if (shown) "btn.animator_window.layer_graph_close.tooltip" else "btn.animator_window.layer_graph.tooltip")) {
                controller.showGraph(if (shown) null else layer.name)
            }
            ImGui.beginDisabled(doc.readOnly)
            row.next()
            ImGui.beginDisabled(index == 0)
            if (strings.tippedWith(ui.iconButton(Icons.ARROW_UP), "btn.animator_window.layer_earlier.tooltip")) edits.move(layer.name, -1)
            ImGui.endDisabled()
            row.next()
            ImGui.beginDisabled(index == layers.lastIndex)
            if (strings.tippedWith(ui.iconButton(Icons.ARROW_DOWN), "btn.animator_window.layer_later.tooltip")) edits.move(layer.name, 1)
            ImGui.endDisabled()
            row.next()
            if (strings.tippedWith(ui.iconButton(Icons.TRASH), "btn.animator_window.remove_layer.tooltip")) edits.remove(layer.name)

            ImGui.setNextItemWidth(ImGui.getContentRegionAvailX())
            if (ImGui.beginCombo("##blend", blendName(layer.blend))) {
                for (b in LayerBlend.entries) if (ImGui.selectable("${blendName(b)}###blend:${b.name}", b == layer.blend)) edits.setBlend(layer.name, b)
                ImGui.endCombo()
            }
            Tooltips.always(strings.getString("lbl.animator_window.layer_blend.tooltip"))

            ui.floatCommit("layer_weight:${layer.name}", ui.labeled("lbl.animator_window.layer_weight"), layer.weight, 0.01f, 0f, 1f, "%.2f")
                ?.let { edits.setWeight(layer.name, it) }
            Tooltips.always(strings.getString("lbl.animator_window.layer_weight.tooltip"))
            layerMask(layer)
            ImGui.endDisabled()

            val off = layer.offStates
            for (state in layer.states) {
                val text = buildString {
                    if (state.name == layer.defaultState) append("${Icons.PLAY} ")
                    append(state.name)
                    if (state.name in off) append("  (${strings.getString("lbl.animator_window.layer_off")})")
                    else append("  ${state.motion}")
                }
                ui.textWrapped(text)
            }
            Tooltips.always(strings.getString("lbl.animator_window.layer_states.tooltip"))
            ImGui.popID()
        }
    }

    /**
     * EDT-169: which graph the canvas shows and edits: the base states or one layer's. Shown once the controller has
     * layers; the Layers section's graph buttons switch it too.
     */
    private fun graphPicker() {
        val layers = controller.layers.layers()
        if (layers.isEmpty()) return
        val base = strings.getString("lbl.animator_window.graph.base")
        val current = controller.graph ?: base
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX())
        if (ImGui.beginCombo("###animator_graph", current)) {
            if (ImGui.selectable("$base###graph:base", controller.graph == null)) controller.showGraph(null)
            for (l in layers) if (ImGui.selectable("${l.name}###graph:layer:${l.name}", l.name == controller.graph)) controller.showGraph(l.name)
            ImGui.endCombo()
        }
        Tooltips.always(strings.getString("lbl.animator_window.graph.tooltip"))
    }

    private fun blendName(b: LayerBlend) = strings.getString("lbl.animator_window.layer_blend.${b.name.lowercase()}")

    private fun maskName(p: MaskPreset) = strings.getString("lbl.animator.mask.${p.name.lowercase()}")

    /** The layer's mask: a preset, and for a subtree its root bone (picked from the preview character when there is one). */
    private fun layerMask(layer: LayerDef) {
        val edits = controller.layers
        val mask = layer.mask
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX())
        if (ImGui.beginCombo("##mask", maskName(mask.preset))) {
            for (p in MaskPreset.entries) if (ImGui.selectable("${maskName(p)}###mask:${p.name}", p == mask.preset)) edits.setMask(layer.name, mask.copy(preset = p))
            ImGui.endCombo()
        }
        Tooltips.always(strings.getString("lbl.animator_window.layer_mask.tooltip"))
        if (mask.preset != MaskPreset.SUBTREE) return
        val bones = controller.preview?.gameObject?.getComponent<SkeletonComponent>()?.pose?.skeleton?.getAllBones()?.map { it.name }
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX())
        if (bones.isNullOrEmpty()) {
            ui.textCommit("layer_bone:${layer.name}", "##bone", mask.rootBone)?.let { edits.setMask(layer.name, mask.copy(rootBone = it.trim())) }
        } else if (ImGui.beginCombo("##bone", mask.rootBone.ifBlank { strings.getString("lbl.animator.select") })) {
            for (bone in bones) if (ImGui.selectable("$bone###bone:$bone", bone == mask.rootBone)) edits.setMask(layer.name, mask.copy(rootBone = bone))
            ImGui.endCombo()
        }
        Tooltips.always(strings.getString("lbl.animator.mask_bone.tooltip"))
    }

    /**
     * Test hook (ANI-25): at the end of each frame, how far each panel's laid-out content reaches past its visible
     * width (`ImGui.getScrollMaxX`, pixels; 0 when everything fits). Nothing scrolls sideways, so more is unreachable.
     */
    internal var layoutProbe: ((panel: String, overflowX: Float) -> Unit)? = null

    private fun probe(panel: String) { layoutProbe?.invoke(panel, ImGui.getScrollMaxX()) }

    internal companion object {
        const val PANEL_WINDOW = "window"
        const val PANEL_LEFT = "left"
        const val PANEL_INSPECTOR = "inspector"
    }
}
