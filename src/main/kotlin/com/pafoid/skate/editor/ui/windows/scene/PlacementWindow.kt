package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.commands.scene.ArrayStep
import com.pafoid.skate.editor.commands.scene.placement.ArrayPreview
import com.pafoid.skate.editor.commands.scene.placement.PlacementSpace
import com.pafoid.skate.editor.events.PlacementAction
import com.pafoid.skate.editor.events.PlacementResult
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.components.FieldRange
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import imgui.ImGui
import imgui.flag.ImGuiCond
import org.joml.Vector3f

/** What the Placement window remembers between frames: the Array step and the captured path. */
class PlacementToolState {
    var count = 5
    val offset = Vector3f(2f, 0f, 0f)
    val rotation = Vector3f()
    val scale = Vector3f(1f)
    var faceAlong = true
    var result: PlacementResult? = null

    /** World positions, in the order the objects were selected. */
    var path: List<Vector3f> = emptyList()
        private set

    fun arrayStep(): ArrayStep =
        ArrayStep(count.coerceIn(1, ArrayStep.MAX_COUNT), Vector3f(offset), Vector3f(rotation), Vector3f(scale))

    /** The path through [objects]' current world positions, in their order. */
    fun capturePath(objects: List<GameObject>) {
        path = objects.map(PlacementSpace::worldPosition)
    }

    fun clearPath() {
        path = emptyList()
    }
}

/**
 * The Placement window: Array, Drop to surface and Align along path for the selected objects. Each button
 * is one undo step; the work is done by PlacementActionHandler.
 */
class PlacementWindow(
    private val engine: Engine,
    private val hasProject: () -> Boolean = { true },
) : EditorWindow(NAME) {
    private val strings = engine.stringManager
    private val state = PlacementToolState()
    private val preview = ArrayPreview()
    private val debugRenderer by lazy { engine.renderer.renderResources.renderers.debug }

    init {
        engine.eventSystem.subscribe<PlacementResult> { state.result = it }
    }

    override val icon: String = Icons.RULER
    override val relatedWindows: List<String> = listOf("window.hierarchy", "window.game_viewport")

    override fun imgui() {
        // Floating on first open in a layout saved before this window existed: a usable size, not a sliver.
        ImGui.setNextWindowSize(FIRST_WIDTH, FIRST_HEIGHT, ImGuiCond.FirstUseEver)
        if (beginWindow(strings)) {
            val scene = engine.sceneManager.currentScene
            header(strings) { if (hasProject() && scene != null) selectionText(scene.selectedGameObjects) }
            when {
                !hasProject() -> EmptyState.noProject(strings, engine.eventSystem)
                scene == null -> EmptyState.noScene(strings)
                else -> tools(scene.selectedGameObjects)
            }
        }
        ImGui.end()
    }

    private fun selectionText(selection: List<GameObject>) {
        ImGui.textWrapped(
            when (selection.size) {
                0 -> strings.getString("placement.selection.none")
                1 -> strings.getString("placement.selection.one")
                else -> strings.getString("placement.selection.count", selection.size)
            },
        )
    }

    private fun resultLine() {
        val result = state.result ?: return
        if (result.warning) ImGui.textColored(1f, 0.6f, 0.2f, 1f, result.message) else ImGui.textWrapped(result.message)
    }

    private fun tools(selection: List<GameObject>) {
        val none = selection.isEmpty()
        ImGui.separatorText(strings.getString("placement.array"))
        // Inspector-style rows, so UI scripts reach each axis (`window.placement/placement.array.offset/Z`).
        var previewing = false
        val countKey = "placement.array.count"
        state.count = MImGui.dragInt(strings.getString(countKey), state.count, COUNT_RANGE, key = countKey)
            .coerceIn(1, ArrayStep.MAX_COUNT)
        previewing = ImGui.isItemActive()
        Tooltips.show(strings, Tooltips.keyFor(countKey))
        previewing = vector("placement.array.offset", state.offset, 0f, 0.05f) or previewing
        previewing = vector("placement.array.rotation", state.rotation, 0f, 0.5f) or previewing
        previewing = vector("placement.array.scale", state.scale, 1f, 0.01f) or previewing
        if (button("${Icons.CLONE} ", "placement.array.apply", none)) {
            engine.eventSystem.publish(PlacementAction.Array(selection, state.arrayStep()))
        } else if (!none && (previewing || ImGui.isItemHovered())) {
            drawPreview(selection)
        }
        resultLine()

        ImGui.separatorText(strings.getString("placement.drop"))
        if (button("${Icons.ARROW_DOWN} ", "placement.drop.apply", none)) {
            engine.eventSystem.publish(PlacementAction.DropToSurface(selection))
        }

        ImGui.separatorText(strings.getString("placement.path"))
        ImGui.textWrapped(strings.getString("placement.path.points", state.path.size))
        if (button("${Icons.ROUTE} ", "placement.path.capture", selection.size < 2)) state.capturePath(selection)
        ImGui.sameLine()
        if (button("", "placement.path.clear", state.path.isEmpty())) state.clearPath()
        val faceKey = "placement.path.face"
        if (strings.tipped(ImGui.checkbox(strings.label(faceKey), state.faceAlong), faceKey)) {
            state.faceAlong = !state.faceAlong
        }
        if (button("${Icons.ROUTE} ", "placement.path.apply", none || state.path.size < 2)) {
            engine.eventSystem.publish(PlacementAction.AlignAlongPath(selection, state.path, state.faceAlong))
        }
    }

    private fun drawPreview(selection: List<GameObject>) {
        for (outline in preview.outlines(selection, state.arrayStep())) {
            val c = outline.corners()
            for ((a, b) in BOX_EDGES) debugRenderer.addOverlayLine3D(c[a], c[b], PREVIEW_COLOR)
        }
    }

    /** True while the row is being edited or hovered, so the preview follows the step as it changes. */
    private fun vector(key: String, values: Vector3f, reset: Float, speed: Float): Boolean {
        MImGui.drawVec3Control(strings.getString(key), values, reset, speed, key = key)
        val hot = ImGui.isAnyItemActive() || ImGui.isItemHovered()
        Tooltips.show(strings, Tooltips.keyFor(key))
        return hot
    }

    private fun button(icon: String, key: String, disabled: Boolean): Boolean {
        if (disabled) ImGui.beginDisabled()
        val clicked = strings.tipped(ImGui.button(strings.label(key, icon)), key)
        if (disabled) ImGui.endDisabled()
        return clicked && !disabled
    }

    companion object {
        const val NAME = "window.placement"
        private val PREVIEW_COLOR = Vector3f(0.3f, 0.9f, 1f)
        private val BOX_EDGES = listOf(
            0 to 1, 2 to 3, 4 to 5, 6 to 7, 0 to 2, 1 to 3, 4 to 6, 5 to 7, 0 to 4, 1 to 5, 2 to 6, 3 to 7,
        )
        private const val FIRST_WIDTH = 420f
        private const val FIRST_HEIGHT = 480f
        private val COUNT_RANGE = FieldRange(1.0, ArrayStep.MAX_COUNT.toDouble(), 0.1)
    }
}
