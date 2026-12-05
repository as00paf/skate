package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.renderer.RenderTraversal
import org.joml.Vector3f

/**
 * Style of the editor selection outline drawn by [SelectionOutlinePass] (REN-58): one silhouette outline of the
 * selected hierarchy, [width] pixels wide at any distance, in [color]; parts hidden behind other geometry at
 * [OCCLUDED_OPACITY]. The hovered hierarchy gets a thinner outline ([hoverWidth]) at [hoverOpacity]. The editor copies
 * its settings in; a width of 0 turns that outline off.
 */
object SelectionOutline {
    const val DEFAULT_WIDTH = 3f
    const val DEFAULT_HOVER_WIDTH = 1.5f
    const val DEFAULT_HOVER_OPACITY = 0.5f
    const val OCCLUDED_OPACITY = 0.3f

    /** Widest outline in pixels: the outline shader samples a (2 * width + 2)² square per pixel. */
    const val MAX_WIDTH = 8f
    val DEFAULT_COLOR = floatArrayOf(1f, 0.6f, 0.1f)

    @Volatile
    var width: Float = DEFAULT_WIDTH
        private set

    @Volatile
    var hoverWidth: Float = DEFAULT_HOVER_WIDTH
        private set

    @Volatile
    var hoverOpacity: Float = DEFAULT_HOVER_OPACITY
        private set

    /** Shared with the draw loop, which only reads it. */
    val color = Vector3f(DEFAULT_COLOR[0], DEFAULT_COLOR[1], DEFAULT_COLOR[2])

    fun configure(
        width: Float, r: Float, g: Float, b: Float,
        hoverWidth: Float = DEFAULT_HOVER_WIDTH, hoverOpacity: Float = DEFAULT_HOVER_OPACITY,
    ) {
        this.width = widthOrDefault(width, DEFAULT_WIDTH)
        this.hoverWidth = widthOrDefault(hoverWidth, DEFAULT_HOVER_WIDTH)
        this.hoverOpacity = if (hoverOpacity.isNaN()) DEFAULT_HOVER_OPACITY else hoverOpacity.coerceIn(0f, 1f)
        color.set(unit(r), unit(g), unit(b))
    }

    private fun widthOrDefault(value: Float, default: Float) = if (value.isNaN()) default else value.coerceIn(0f, MAX_WIDTH)

    private fun unit(value: Float) = if (value.isNaN()) 0f else value.coerceIn(0f, 1f)

    /**
     * Fills [selected] and [hovered] with the drawn meshes (enabled render component and transform) whose object or
     * ancestor is selected or hovered ([SelectionHighlight]: selection wins over hover). Nothing while the scene runs,
     * and nothing for an outline whose width is 0. Returns true when either list has something to draw.
     */
    fun collect(scene: Scene, selected: MutableList<GameObject>, hovered: MutableList<GameObject>): Boolean {
        selected.clear()
        hovered.clear()
        if (scene.isRunning || (scene.selectedGameObject == null && scene.hoveredGameObject == null)) return false
        val drawSelected = width > 0f
        val drawHovered = hoverWidth > 0f && hoverOpacity > 0f
        if (!drawSelected && !drawHovered) return false
        RenderTraversal.forEachRendered(scene) { go ->
            val renderComponent = go.getComponent<RenderComponent>()
            if (renderComponent != null && renderComponent.enabled && renderComponent.model != null &&
                go.getComponent<Transform>()?.enabled == true
            ) {
                when (SelectionHighlight.stateOf(go, scene)) {
                    SelectionHighlight.SELECTED -> if (drawSelected) selected.add(go)
                    SelectionHighlight.HOVERED -> if (drawHovered) hovered.add(go)
                }
            }
        }
        return selected.isNotEmpty() || hovered.isNotEmpty()
    }
}
